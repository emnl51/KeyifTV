package com.cinandro.tv.data.plugin

import com.cinandro.tv.data.local.CinandroDao
import com.cinandro.tv.data.local.InstalledPluginEntity
import com.cinandro.tv.data.local.PluginSettingsEntity
import com.cinandro.tv.domain.model.InstalledPluginInfo
import com.cinandro.tv.domain.model.PluginInstallState
import com.cinandro.tv.domain.model.PluginSettings
import com.cinandro.tv.plugin.api.ContentSourcePlugin
import com.cinandro.tv.plugin.api.PluginApiConstants
import com.cinandro.tv.plugin.api.PluginCatalogEntry
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates lifecycle of bundled and installed declarative JSON plugins:
 * install, atomic update, enable/disable, clean uninstall, single-instance
 * loading, Room persistence, and Safe Mode automatic fault isolation.
 */
class PluginManager(
    private val dao: CinandroDao,
    private val installer: PluginInstaller
) {
    private val loadedPlugins = ConcurrentHashMap<String, ContentSourcePlugin>()
    private val loadMutex = Mutex()
    @Volatile
    private var initialized = false

    val installState: StateFlow<PluginInstallState> = installer.installState

    fun observeInstalledPlugins(): Flow<List<InstalledPluginInfo>> =
        dao.observeInstalledPlugins().map { list -> list.map { it.toDomain() } }

    fun observePluginSettings(): Flow<PluginSettings> =
        dao.observePluginSettings().map { it?.toDomain() ?: PluginSettings() }

    suspend fun getPluginSettings(): PluginSettings = withContext(Dispatchers.IO) {
        dao.getPluginSettingsOnce()?.toDomain() ?: PluginSettings().also { defaults ->
            dao.upsertPluginSettings(PluginSettingsEntity.fromDomain(defaults))
        }
    }

    suspend fun initialize(): Unit = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val settings = getPluginSettings()
            val now = System.currentTimeMillis()

            // Register or update bundled in-app plugins while preserving user's enabled toggle
            BundledPluginCatalog.createAll().forEach { bundled ->
                val existing = dao.getInstalledPluginById(bundled.id)
                val shouldEnable = existing?.isEnabled ?: true
                val entity = InstalledPluginEntity(
                    pluginId = bundled.id,
                    repoId = "builtin",
                    repoName = "Yerleşik Modül",
                    name = bundled.name,
                    version = bundled.version,
                    apiVersion = bundled.apiVersion,
                    description = bundled.description,
                    authorsLabel = bundled.authors.joinToString(", ").ifBlank { "Cinandro" },
                    language = bundled.language,
                    iconUrl = null,
                    pluginUrl = "builtin://${bundled.id}",
                    fileSize = 0L,
                    fileHash = null,
                    localPackagePath = null,
                    isBundled = true,
                    isEnabled = shouldEnable,
                    statusCode = 1,
                    failureCount = existing?.failureCount ?: 0,
                    autoDisabledBySafeMode = existing?.autoDisabledBySafeMode ?: false,
                    lastError = existing?.lastError,
                    installedAtMs = existing?.installedAtMs ?: now,
                    updatedAtMs = now
                )
                dao.upsertInstalledPlugin(entity)
                if (shouldEnable) {
                    loadedPlugins[bundled.id] = bundled
                } else {
                    loadedPlugins.remove(bundled.id)
                }
            }

            // Load enabled remote declarative JSON plugins unless Safe Mode blocks non-bundled modules
            val installed = dao.getInstalledPluginsOnce()
            installed.filter { !it.isBundled }.forEach { entity ->
                if (entity.isEnabled && !entity.autoDisabledBySafeMode && !settings.safeModeEnabled) {
                    loadFromDiskIntoMemory(entity, settings)
                } else {
                    loadedPlugins.remove(entity.pluginId)
                }
            }
            initialized = true
        }
    }

    suspend fun getActivePlugins(): List<ContentSourcePlugin> {
        if (!initialized) {
            initialize()
        }
        val settings = getPluginSettings()
        return loadedPlugins.values
            .filter { plugin -> plugin.isBundled || !settings.safeModeEnabled }
            .sortedWith(compareByDescending<ContentSourcePlugin> { it.isBundled }.thenBy { it.name })
    }

    fun getLoadedPluginById(pluginId: String): ContentSourcePlugin? = loadedPlugins[pluginId]

    suspend fun installOrUpdateFromCatalog(entry: PluginCatalogEntry): Result<InstalledPluginInfo> =
        withContext(Dispatchers.IO) {
            val settings = getPluginSettings()
            if (entry.apiVersion !in PluginApiConstants.MIN_SUPPORTED_API_VERSION..PluginApiConstants.CURRENT_API_VERSION) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "${entry.name} eklentisi uyumsuz API sürümü (v${entry.apiVersion}) gerektiriyor."
                    )
                )
            }

            val existing = dao.getInstalledPluginById(entry.id)
            val pkgResult = installer.installOrUpdate(entry, settings)
            val verifiedPkg = pkgResult.getOrElse { return@withContext Result.failure(it) }

            val now = System.currentTimeMillis()
            val shouldEnable = existing?.isEnabled ?: (entry.status != 0)
            val entity = InstalledPluginEntity(
                pluginId = entry.id,
                repoId = entry.repoId,
                repoName = entry.repoName,
                name = verifiedPkg.manifest.name.ifBlank { entry.name },
                version = verifiedPkg.manifest.version,
                apiVersion = verifiedPkg.manifest.apiVersion,
                description = verifiedPkg.manifest.description.ifBlank { entry.description },
                authorsLabel = verifiedPkg.manifest.authors
                    .ifEmpty { entry.authors }
                    .joinToString(", ")
                    .ifBlank { entry.repoName },
                language = verifiedPkg.manifest.language.ifBlank { entry.language },
                iconUrl = verifiedPkg.manifest.iconUrl ?: entry.iconUrl,
                pluginUrl = entry.pluginUrl,
                fileSize = verifiedPkg.actualByteSize,
                fileHash = verifiedPkg.sha256Hex,
                localPackagePath = verifiedPkg.localManifestPath,
                isBundled = false,
                isEnabled = shouldEnable,
                statusCode = entry.status,
                failureCount = 0,
                autoDisabledBySafeMode = false,
                lastError = null,
                installedAtMs = existing?.installedAtMs ?: now,
                updatedAtMs = now
            )

            loadMutex.withLock {
                dao.upsertInstalledPlugin(entity)
                if (shouldEnable && !settings.safeModeEnabled) {
                    loadedPlugins[entry.id] = DeclarativeJsonPlugin(
                        manifest = verifiedPkg.manifest,
                        httpsOnly = settings.httpsOnly,
                        requestTimeoutMs = settings.requestTimeoutMs
                    )
                } else {
                    loadedPlugins.remove(entry.id)
                }
            }

            Result.success(entity.toDomain())
        }

    suspend fun uninstallPlugin(pluginId: String): Result<Unit> = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val existing = dao.getInstalledPluginById(pluginId)
                ?: return@withLock Result.failure(IllegalStateException("Eklenti bulunamadı."))
            if (existing.isBundled) {
                return@withLock Result.failure(
                    IllegalStateException("Yerleşik modüller kaldırılamaz; devre dışı bırakabilirsiniz.")
                )
            }
            loadedPlugins.remove(pluginId)
            installer.deleteInstalledFiles(pluginId)
            dao.deleteInstalledPlugin(pluginId)
            Result.success(Unit)
        }
    }

    suspend fun setPluginEnabled(pluginId: String, enabled: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            loadMutex.withLock {
                val existing = dao.getInstalledPluginById(pluginId)
                    ?: return@withLock Result.failure(IllegalStateException("Eklenti bulunamadı."))
                val settings = getPluginSettings()
                val now = System.currentTimeMillis()
                dao.updateInstalledPluginHealth(
                    pluginId = pluginId,
                    failureCount = if (enabled) 0 else existing.failureCount,
                    autoDisabled = false,
                    enabled = enabled,
                    lastError = if (enabled) null else existing.lastError,
                    updatedAtMs = now
                )
                val updated = existing.copy(
                    isEnabled = enabled,
                    failureCount = if (enabled) 0 else existing.failureCount,
                    autoDisabledBySafeMode = false,
                    lastError = if (enabled) null else existing.lastError,
                    updatedAtMs = now
                )
                if (enabled) {
                    if (updated.isBundled) {
                        BundledPluginCatalog.createAll().firstOrNull { it.id == pluginId }?.let {
                            loadedPlugins[pluginId] = it
                        }
                    } else if (!settings.safeModeEnabled) {
                        loadFromDiskIntoMemory(updated, settings)
                    }
                } else {
                    loadedPlugins.remove(pluginId)
                }
                Result.success(Unit)
            }
        }

    suspend fun setSafeModeEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        val updated = getPluginSettings().copy(safeModeEnabled = enabled)
        dao.upsertPluginSettings(PluginSettingsEntity.fromDomain(updated))
        initialized = false
        initialize()
    }

    suspend fun updatePluginSettings(transform: (PluginSettings) -> PluginSettings) =
        withContext(Dispatchers.IO) {
            val current = getPluginSettings()
            val next = transform(current)
            dao.upsertPluginSettings(PluginSettingsEntity.fromDomain(next))
            initialized = false
            initialize()
        }

    suspend fun recordPluginSuccess(pluginId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getInstalledPluginById(pluginId) ?: return@withContext
        if (existing.failureCount > 0 || existing.lastError != null) {
            dao.updateInstalledPluginHealth(
                pluginId = pluginId,
                failureCount = 0,
                autoDisabled = false,
                enabled = existing.isEnabled,
                lastError = null,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordPluginFailure(pluginId: String, error: Throwable?) = withContext(Dispatchers.IO) {
        val existing = dao.getInstalledPluginById(pluginId) ?: return@withContext
        val settings = getPluginSettings()
        val nextFailures = existing.failureCount + 1
        val shouldAutoDisable = !existing.isBundled && nextFailures >= settings.autoDisableThreshold
        val errorMessage = error?.message?.take(240) ?: "Eklenti çalıştırma hatası"

        dao.updateInstalledPluginHealth(
            pluginId = pluginId,
            failureCount = nextFailures,
            autoDisabled = shouldAutoDisable,
            enabled = if (shouldAutoDisable) false else existing.isEnabled,
            lastError = if (shouldAutoDisable) {
                "Güvenli Mod tarafından otomatik kapatıldı ($nextFailures hata): $errorMessage"
            } else {
                errorMessage
            },
            updatedAtMs = System.currentTimeMillis()
        )
        if (shouldAutoDisable) {
            loadedPlugins.remove(pluginId)
        }
    }

    fun clearInstallState() = installer.clearInstallState()

    private suspend fun loadFromDiskIntoMemory(
        entity: InstalledPluginEntity,
        settings: PluginSettings
    ) {
        val path = entity.localPackagePath.orEmpty()
        if (path.isBlank()) {
            loadedPlugins.remove(entity.pluginId)
            return
        }
        installer.readVerifiedLocalManifest(
            localManifestPath = path,
            expectedSha256 = entity.fileHash,
            httpsOnly = settings.httpsOnly
        ).fold(
            onSuccess = { manifest ->
                loadedPlugins[entity.pluginId] = DeclarativeJsonPlugin(
                    manifest = manifest,
                    httpsOnly = settings.httpsOnly,
                    requestTimeoutMs = settings.requestTimeoutMs
                )
            },
            onFailure = { err ->
                loadedPlugins.remove(entity.pluginId)
                dao.updateInstalledPluginHealth(
                    pluginId = entity.pluginId,
                    failureCount = entity.failureCount + 1,
                    autoDisabled = true,
                    enabled = false,
                    lastError = err.message ?: "Manifest doğrulama hatası",
                    updatedAtMs = System.currentTimeMillis()
                )
            }
        )
    }
}
