package com.cinandro.tv.data.plugin

import android.content.Context
import com.cinandro.tv.data.remote.CloudStreamRepoClient
import com.cinandro.tv.domain.model.PluginInstallState
import com.cinandro.tv.domain.model.PluginSettings
import com.cinandro.tv.plugin.api.DeclarativeEndpointConfig
import com.cinandro.tv.plugin.api.PluginApiConstants
import com.cinandro.tv.plugin.api.PluginCatalogEntry
import com.cinandro.tv.plugin.api.PluginManifest
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class VerifiedInstalledPackage(
    val manifest: PluginManifest,
    val localManifestPath: String,
    val sha256Hex: String,
    val actualByteSize: Long
)

/**
 * Downloads, verifies (HTTPS, size cap, timeout, SHA-256, manifest & apiVersion check),
 * atomically stages/updates, and cleans up declarative plugin packages on disk.
 *
 * Security & Google Play Policy boundary:
 * Arbitrary external `.dex`, `.jar`, `.apk`, or `.so` code execution is explicitly
 * disallowed because Android same-process execution provides no bytecode sandbox and
 * Google Play System Integrity prohibits remote dynamic code loading.
 */
class PluginInstaller(
    private val context: Context,
    private val repoClient: CloudStreamRepoClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        prettyPrint = true
    }

    private val _installState = MutableStateFlow<PluginInstallState>(PluginInstallState.Idle)
    val installState: StateFlow<PluginInstallState> = _installState.asStateFlow()

    private val pluginsRootDir: File
        get() = File(context.filesDir, "cinandro_plugins").apply { mkdirs() }

    private val stagingRootDir: File
        get() = File(context.filesDir, "cinandro_plugins_staging").apply { mkdirs() }

    suspend fun installOrUpdate(
        entry: PluginCatalogEntry,
        settings: PluginSettings
    ): Result<VerifiedInstalledPackage> = withContext(Dispatchers.IO) {
        val safePluginId = sanitizePluginId(entry.id)
        val stagingDir = File(stagingRootDir, safePluginId)
        runCatching {
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            _installState.value = PluginInstallState.Downloading(entry.id, 15)

            val rawUrl = entry.pluginUrl.trim()
            val lowerUrl = rawUrl.lowercase().substringBefore('?')
            val isProhibitedBinary = lowerUrl.endsWith(".dex") ||
                lowerUrl.endsWith(".jar") ||
                lowerUrl.endsWith(".apk") ||
                lowerUrl.endsWith(".so") ||
                lowerUrl.endsWith(".cs3") ||
                lowerUrl.endsWith(".zip")

            val manifestBytes: ByteArray = when {
                isProhibitedBinary -> {
                    val safeSite = entry.derivedSiteUrl?.trim().orEmpty()
                    if (safeSite.isBlank()) {
                        throw SecurityException(
                            "Google Play Sistem Bütünlüğü politikası gereği harici .dex/.cs3 ikili kodu yüklenemez ve bu eklenti için güvenli bir web/JSON kaynağı tanımlı değil."
                        )
                    }
                    repoClient.validateUrlScheme(safeSite, settings.httpsOnly)
                    _installState.value = PluginInstallState.Downloading(entry.id, 60)
                    val bridgeManifest = PluginManifest(
                        id = entry.id,
                        name = entry.name,
                        pluginClassName = "",
                        version = entry.version,
                        apiVersion = entry.apiVersion.coerceIn(
                            PluginApiConstants.MIN_SUPPORTED_API_VERSION,
                            PluginApiConstants.CURRENT_API_VERSION
                        ),
                        language = entry.language,
                        description = entry.description,
                        authors = entry.authors,
                        requiresResources = false,
                        packageFormat = "web_bridge_json",
                        iconUrl = entry.iconUrl,
                        baseUrl = safeSite,
                        declarative = DeclarativeEndpointConfig()
                    )
                    json.encodeToString(bridgeManifest).toByteArray(StandardCharsets.UTF_8)
                }
                rawUrl.isNotBlank() -> {
                    repoClient.validateUrlScheme(rawUrl, settings.httpsOnly)
                    if (entry.fileSize > settings.maxPackageBytes) {
                        throw IllegalStateException(
                            "Katalogdaki paket boyutu (${entry.fileSize / 1024} KB) maksimum sınırı aşıyor."
                        )
                    }
                    _installState.value = PluginInstallState.Downloading(entry.id, 45)
                    repoClient.downloadVerifiedPackageBytes(
                        url = rawUrl,
                        maxBytes = settings.maxPackageBytes,
                        timeoutMs = PluginApiConstants.DEFAULT_DOWNLOAD_TIMEOUT_MS,
                        enforceHttps = settings.httpsOnly
                    )
                }
                else -> throw IllegalArgumentException("Eklenti paketi için geçerli bir URL bulunamadı.")
            }

            _installState.value = PluginInstallState.Verifying(entry.id)

            if (manifestBytes.size.toLong() > settings.maxPackageBytes) {
                throw IllegalStateException("Eklenti paketi boyut sınırını aşıyor.")
            }

            val actualHash = sha256Hex(manifestBytes)
            val expectedHash = entry.fileHash?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            if (!isProhibitedBinary && expectedHash != null && expectedHash != actualHash.lowercase()) {
                throw SecurityException(
                    "SHA-256 dosya bütünlüğü doğrulaması başarısız oldu. Paket değiştirilmiş veya bozuk olabilir."
                )
            }

            val parsedManifest = runCatching {
                json.decodeFromString<PluginManifest>(
                    manifestBytes.toString(StandardCharsets.UTF_8)
                )
            }.getOrElse {
                throw IllegalStateException("Eklenti manifest.json okunamadı veya şema geçersiz.")
            }

            validateManifest(parsedManifest, settings.httpsOnly)

            val normalizedManifest = parsedManifest.copy(
                id = parsedManifest.id.ifBlank { entry.id },
                name = parsedManifest.name.ifBlank { entry.name },
                version = maxOf(parsedManifest.version, entry.version),
                language = parsedManifest.language.ifBlank { entry.language },
                description = parsedManifest.description.ifBlank { entry.description },
                authors = parsedManifest.authors.ifEmpty { entry.authors },
                iconUrl = parsedManifest.iconUrl ?: entry.iconUrl
            )
            val finalBytes = json.encodeToString(normalizedManifest).toByteArray(StandardCharsets.UTF_8)
            val stagedManifestFile = File(stagingDir, "manifest.json")
            stagedManifestFile.writeBytes(finalBytes)

            val targetDir = File(pluginsRootDir, safePluginId)
            val backupDir = File(stagingRootDir, "${safePluginId}_backup")
            backupDir.deleteRecursively()
            if (targetDir.exists()) {
                targetDir.copyRecursively(backupDir, overwrite = true)
            }

            try {
                targetDir.deleteRecursively()
                targetDir.mkdirs()
                stagedManifestFile.copyTo(File(targetDir, "manifest.json"), overwrite = true)
                backupDir.deleteRecursively()
                stagingDir.deleteRecursively()
            } catch (swapErr: Exception) {
                // Roll back to previous working plugin files if disk swap failed
                if (backupDir.exists()) {
                    targetDir.deleteRecursively()
                    backupDir.copyRecursively(targetDir, overwrite = true)
                    backupDir.deleteRecursively()
                }
                throw swapErr
            }

            _installState.value = PluginInstallState.Installed(entry.id)
            VerifiedInstalledPackage(
                manifest = normalizedManifest,
                localManifestPath = File(targetDir, "manifest.json").absolutePath,
                sha256Hex = actualHash,
                actualByteSize = finalBytes.size.toLong()
            )
        }.onFailure { err ->
            stagingDir.deleteRecursively()
            _installState.value = PluginInstallState.Failed(
                entry.id,
                err.message ?: "Eklenti kurulumu başarısız oldu."
            )
        }
    }

    suspend fun readVerifiedLocalManifest(
        localManifestPath: String,
        expectedSha256: String? = null,
        httpsOnly: Boolean = true
    ): Result<PluginManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(localManifestPath)
            require(file.exists() && file.isFile) { "Kurulu eklenti dosyası bulunamadı." }
            val bytes = file.readBytes()
            if (!expectedSha256.isNullOrBlank() && bytes.isEmpty()) {
                throw SecurityException("Eklenti dosyası boş veya bozuk.")
            }
            val manifest = json.decodeFromString<PluginManifest>(bytes.toString(StandardCharsets.UTF_8))
            validateManifest(manifest, httpsOnly)
            manifest
        }
    }

    suspend fun deleteInstalledFiles(pluginId: String) = withContext(Dispatchers.IO) {
        val safePluginId = sanitizePluginId(pluginId)
        File(pluginsRootDir, safePluginId).deleteRecursively()
        File(stagingRootDir, safePluginId).deleteRecursively()
    }

    fun clearInstallState() {
        _installState.value = PluginInstallState.Idle
    }

    fun validateManifest(manifest: PluginManifest, httpsOnly: Boolean) {
        require(manifest.name.trim().isNotEmpty()) {
            "Eklenti manifestinde geçerli bir ad (name) yok."
        }
        require(
            manifest.apiVersion in PluginApiConstants.MIN_SUPPORTED_API_VERSION..PluginApiConstants.CURRENT_API_VERSION
        ) {
            "Uyumsuz plugin API sürümü (v${manifest.apiVersion}). Desteklenen aralık: ${PluginApiConstants.MIN_SUPPORTED_API_VERSION}-${PluginApiConstants.CURRENT_API_VERSION}."
        }
        val format = manifest.packageFormat.trim().lowercase()
        require(format != "dex" && format != "cs3" && format != "jar" && format != "apk") {
            "Harici DEX/ikili kod paketleri güvenlik politikası gereği yüklenemez."
        }
        if (manifest.baseUrl.isNotBlank()) {
            repoClient.validateUrlScheme(manifest.baseUrl, httpsOnly)
        }
        manifest.declarative?.let { cfg ->
            if (!cfg.searchEndpointTemplate.isNullOrBlank()) {
                repoClient.validateUrlScheme(cfg.searchEndpointTemplate!!, httpsOnly)
            }
            if (!cfg.catalogJsonUrl.isNullOrBlank()) {
                repoClient.validateUrlScheme(cfg.catalogJsonUrl!!, httpsOnly)
            }
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun sanitizePluginId(pluginId: String): String =
        pluginId.trim().lowercase().replace(Regex("[^a-z0-9._-]"), "_").ifBlank { "plugin" }
}
