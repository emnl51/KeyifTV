package com.keyif.tv.cloudstream

import android.content.Context
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import dalvik.system.PathClassLoader
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json

sealed class PluginLoadOutcome {
    data class Success(val instance: LoadedPluginInstance) : PluginLoadOutcome()
    data class Failure(
        val pluginId: String,
        val reason: String,
        val cause: Throwable? = null
    ) : PluginLoadOutcome()
}

data class ValidatedCs3Archive(
    val manifest: CloudStreamPluginManifest,
    val hasClassesDex: Boolean,
    val dexFiles: List<String>,
    val sha256: String,
    val totalUncompressedBytes: Long
)

fun interface PluginClassLoaderFactory {
    fun create(archiveFile: File, parentClassLoader: ClassLoader): ClassLoader
}

/**
 * Validates `.cs3` archives (`manifest.json` + `classes.dex` / ZIP integrity),
 * enforces read-only DEX permissions before `PathClassLoader` loading (Android 14+/API 34-35),
 * invokes `BasePlugin` / `Plugin` lifecycle hooks, and isolates failures cleanly.
 */
class CloudStreamPluginLoader(
    private val context: Context,
    private val classLoaderFactory: PluginClassLoaderFactory = PluginClassLoaderFactory { file, parent ->
        PathClassLoader(file.absolutePath, parent)
    },
    private val hostApiVersion: Int = CloudStreamRuntimeHost.HOST_API_VERSION
) {
    private val tag = "CloudStreamPluginLoader"
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val loadedPlugins = ConcurrentHashMap<String, Pair<BasePlugin, LoadedPluginInstance>>()

    fun getLoadedPlugins(): List<LoadedPluginInstance> =
        loadedPlugins.values.map { it.second }

    fun isPluginLoaded(pluginId: String): Boolean =
        loadedPlugins.containsKey(pluginId)

    fun validateArchive(
        archiveFile: File,
        expectedSha256: String? = null
    ): Result<ValidatedCs3Archive> = runCatching {
        require(archiveFile.exists() && archiveFile.isFile) {
            "Eklenti dosyası bulunamadı: ${archiveFile.name}"
        }
        val length = archiveFile.length()
        require(length in 64L..MAX_ARCHIVE_BYTES) {
            "Geçersiz .cs3 dosya boyutu ($length bayt)"
        }

        val actualSha = computeSha256(archiveFile)
        val cleanExpected = expectedSha256
            ?.trim()
            ?.removePrefix("sha256-")
            ?.removePrefix("SHA256-")
            ?.removePrefix("sha256:")
            ?.removePrefix("SHA256:")
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
        if (cleanExpected != null) {
            require(actualSha == cleanExpected) {
                "SHA-256 doğrulaması başarısız (beklenen=$cleanExpected, okunan=$actualSha)"
            }
        }

        var manifestBytes: ByteArray? = null
        val dexEntries = mutableListOf<String>()
        var entryCount = 0
        var totalUncompressedBytes = 0L

        ZipInputStream(archiveFile.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount += 1
                require(entryCount <= MAX_ZIP_ENTRIES) {
                    "Arşiv giriş sınırı aşıldı ($MAX_ZIP_ENTRIES)"
                }
                val entryName = entry.name
                validateSafeEntryName(entryName)

                if (!entry.isDirectory) {
                    val content = readBoundedEntryBytes(zip, MAX_UNCOMPRESSED_BYTES - totalUncompressedBytes)
                    totalUncompressedBytes += content.size
                    when {
                        entryName == MANIFEST_ENTRY -> manifestBytes = content
                        DEX_ENTRY_REGEX.matches(entryName) -> dexEntries += entryName
                    }
                }
                zip.closeEntry()
            }
        }

        val rawManifest = manifestBytes ?: error("manifest.json arşiv içinde bulunamadı")
        val manifest = json.decodeFromString<CloudStreamPluginManifest>(rawManifest.decodeToString())
        require(manifest.pluginClassName.isNotBlank()) {
            "manifest.json içinde pluginClassName boş"
        }
        require(dexEntries.contains("classes.dex")) {
            "classes.dex arşiv içinde bulunamadı"
        }
        require(manifest.apiVersion <= 0 || manifest.apiVersion <= hostApiVersion) {
            "Eklenti API sürümü (${manifest.apiVersion}) uyumsuz (desteklenen <= $hostApiVersion)"
        }

        ValidatedCs3Archive(
            manifest = manifest,
            hasClassesDex = true,
            dexFiles = dexEntries.sorted(),
            sha256 = actualSha,
            totalUncompressedBytes = totalUncompressedBytes
        )
    }

    @Synchronized
    fun loadPlugin(
        pluginId: String,
        repoUrl: String,
        archiveFile: File,
        expectedSha256: String? = null
    ): PluginLoadOutcome {
        val validatedResult = validateArchive(archiveFile, expectedSha256)
        val validated = validatedResult.getOrElse { err ->
            return PluginLoadOutcome.Failure(
                pluginId = pluginId,
                reason = err.message ?: "Arşiv doğrulanamadı",
                cause = err
            )
        }

        // Clean any prior instance of this plugin before reloading
        unloadPlugin(pluginId)

        // Android 14+ (API 34/35) requires dynamic code files to be read-only before PathClassLoader
        if (archiveFile.canWrite()) {
            val readOnlyApplied = archiveFile.setReadOnly()
            if (!readOnlyApplied && archiveFile.canWrite()) {
                return PluginLoadOutcome.Failure(
                    pluginId = pluginId,
                    reason = "Güvenli yükleme için .cs3 dosyası salt-okunur yapılamadı"
                )
            }
        }

        var pluginInstance: BasePlugin? = null
        return try {
            val hostClassLoader = this::class.java.classLoader ?: context.classLoader
            val pluginClassLoader = classLoaderFactory.create(archiveFile, hostClassLoader)
            val clazz = pluginClassLoader.loadClass(validated.manifest.pluginClassName)

            val hasPluginAnnotation = clazz.getAnnotation(CloudstreamPlugin::class.java) != null
            if (!hasPluginAnnotation) {
                BridgeLog.w(tag, "Plugin ${validated.manifest.pluginClassName} missing @CloudstreamPlugin annotation")
            }

            require(BasePlugin::class.java.isAssignableFrom(clazz)) {
                "Eklenti giriş sınıfı BasePlugin/Plugin türevi değil: ${clazz.name}"
            }

            // Ensure class identity matches host CloudStream bridge (no duplicate BasePlugin)
            CloudStreamRuntimeHost.bindContext(context)
            val loaded = clazz.getDeclaredConstructor().newInstance() as BasePlugin
            pluginInstance = loaded
            loaded.registeredPluginId = pluginId
            loaded.pluginFilename = archiveFile.absolutePath
            loaded.__filename = archiveFile.absolutePath

            // Invoke BasePlugin.load(Context) (which delegates to load() if not overridden)
            loaded.load(context)

            val providers = CloudStreamProviderRegistry.getProvidersForPlugin(pluginId)
            val extractors = CloudStreamExtractorRegistry.getExtractorsForPlugin(pluginId)
            BridgeLog.d(
                tag,
                "Loaded plugin '$pluginId' (${validated.manifest.pluginClassName}): providers=${providers.map { it.name }}, extractors=${extractors.size}"
            )

            val instance = LoadedPluginInstance(
                pluginId = pluginId,
                repoUrl = repoUrl,
                manifest = validated.manifest,
                filePath = archiveFile.absolutePath,
                sha256 = validated.sha256,
                registeredProviders = providers.map { it.name },
                registeredExtractors = extractors.map { it.name },
                loadedAtMs = System.currentTimeMillis()
            )
            loadedPlugins[pluginId] = loaded to instance
            PluginLoadOutcome.Success(instance)
        } catch (t: Throwable) {
            BridgeLog.e(tag, "Failed loading plugin $pluginId", t)
            runCatching { pluginInstance?.beforeUnload() }
            CloudStreamProviderRegistry.unregisterPlugin(pluginId)
            CloudStreamExtractorRegistry.unregisterPlugin(pluginId)
            loadedPlugins.remove(pluginId)
            PluginLoadOutcome.Failure(
                pluginId = pluginId,
                reason = t.message ?: t.javaClass.simpleName,
                cause = t
            )
        }
    }

    @Synchronized
    fun unloadPlugin(pluginId: String): Boolean {
        val pair = loadedPlugins.remove(pluginId)
        val existed = pair != null
        runCatching { pair?.first?.beforeUnload() }
        CloudStreamProviderRegistry.unregisterPlugin(pluginId)
        CloudStreamExtractorRegistry.unregisterPlugin(pluginId)
        return existed
    }

    @Synchronized
    fun unloadAll() {
        val ids = loadedPlugins.keys.toList()
        ids.forEach { unloadPlugin(it) }
        CloudStreamProviderRegistry.clearAll()
        CloudStreamExtractorRegistry.clearAll()
    }

    private fun validateSafeEntryName(entryName: String) {
        require(entryName.isNotBlank()) { "Boş ZIP giriş adı" }
        require(!entryName.startsWith("/") && !entryName.startsWith("\\")) {
            "Güvensiz mutlak arşiv yolu: $entryName"
        }
        val normalizedSegments = entryName.replace('\\', '/').split('/')
        require(normalizedSegments.none { it == ".." }) {
            "Zip-Slip yol geçişi engellendi: $entryName"
        }
    }

    private fun readBoundedEntryBytes(zip: ZipInputStream, maxRemaining: Long): ByteArray {
        val buffer = ByteArray(8 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = zip.read(buffer)
            if (read <= 0) break
            total += read
            require(total <= maxRemaining) {
                "Arşiv açılma boyutu güvenli sınırı aştı"
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        private const val MANIFEST_ENTRY = "manifest.json"
        private val DEX_ENTRY_REGEX = Regex("^classes\\d*\\.dex$")
        private const val MAX_ARCHIVE_BYTES = 25L * 1024L * 1024L
        private const val MAX_UNCOMPRESSED_BYTES = 64L * 1024L * 1024L
        private const val MAX_ZIP_ENTRIES = 2_048

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
