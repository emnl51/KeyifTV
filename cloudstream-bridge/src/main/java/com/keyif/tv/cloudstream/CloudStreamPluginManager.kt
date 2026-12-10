package com.keyif.tv.cloudstream

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface CloudStreamPreferencesStore {
    suspend fun loadSnapshot(): CloudStreamPluginPreferencesSnapshot
    suspend fun saveSnapshot(snapshot: CloudStreamPluginPreferencesSnapshot)
}

data class CloudStreamManagerUiState(
    val repositories: List<CloudStreamRepoConfig> = emptyList(),
    val plugins: List<CloudStreamInstalledPluginConfig> = emptyList(),
    val loadedPluginIds: Set<String> = emptySet(),
    val availableUpdatesByPluginId: Map<String, Int> = emptyMap(),
    val restorableBuiltInRepos: List<BuiltInCloudStreamRepoSpec> = emptyList(),
    val shortCodePresets: List<CloudStreamShortCodePreset> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val lastError: String? = null
)

/**
 * Coordinates repository registration, explicit per-repository security consent gating,
 * built-in repository seeding/syncing, verified `.cs3` downloads/updates, and runtime loading.
 */
class CloudStreamPluginManager(
    private val manifestClient: RepositoryManifestClient,
    private val downloadManager: PluginDownloadManager,
    private val pluginLoader: CloudStreamPluginLoader,
    private val preferencesStore: CloudStreamPreferencesStore,
    private val defaultBuiltInRepos: List<BuiltInCloudStreamRepoSpec> = emptyList()
) {
    private val stateMutex = Mutex()
    private val builtInSyncMutex = Mutex()
    private val latestRemoteMetadataByKey = ConcurrentHashMap<String, CloudStreamPluginMetadata>()

    private val normalizedBuiltInSpecs: List<Pair<String, BuiltInCloudStreamRepoSpec>> by lazy {
        defaultBuiltInRepos.mapNotNull { spec ->
            runCatching {
                val normalized = RepositoryManifestClient.normalizeHttpsUrl(spec.url)
                normalized to spec.copy(url = normalized)
            }.getOrNull()
        }
    }

    private val _state = MutableStateFlow(CloudStreamManagerUiState())
    val state: StateFlow<CloudStreamManagerUiState> = _state.asStateFlow()

    @Volatile
    private var initialized = false
    private val initCompleted = CompletableDeferred<Unit>()

    fun isInitialized(): Boolean = initialized

    suspend fun awaitInitialized() {
        initCompleted.await()
    }

    suspend fun ensureInitialized() {
        if (initialized) return
        initializeFromStorage()
    }

    suspend fun initializeFromStorage() {
        stateMutex.withLock {
            if (initialized) return
            try {
                val initialSnapshot = preferencesStore.loadSnapshot()
                val snapshot = seedBuiltInRepositoriesIfNeeded(initialSnapshot)
                val consentedRepoMap = snapshot.repositories.associateBy { it.url }

                val updatedPlugins = snapshot.plugins.map { plugin ->
                    val repo = consentedRepoMap[plugin.repoUrl]
                    val canAutoLoad = plugin.enabled &&
                        repo != null &&
                        repo.enabled &&
                        repo.consentGranted &&
                        !plugin.localFilePath.isNullOrBlank()

                    if (!canAutoLoad) {
                        if (plugin.enabled && (repo == null || !repo.consentGranted)) {
                            plugin.copy(enabled = false, lastError = "Depo güvenlik onayı gerekli")
                        } else {
                            plugin
                        }
                    } else {
                        val file = File(plugin.localFilePath!!)
                        val expectedDigest = plugin.expectedSha256?.takeIf { it.isNotBlank() }
                            ?: plugin.actualSha256
                        when (val outcome = pluginLoader.loadPlugin(plugin.pluginId, plugin.repoUrl, file, expectedDigest)) {
                            is PluginLoadOutcome.Success -> plugin.copy(
                                actualSha256 = outcome.instance.sha256,
                                lastError = null
                            )
                            is PluginLoadOutcome.Failure -> {
                                BridgeLog.w(
                                    "CloudStreamPluginMgr",
                                    "Auto-load failed for '${plugin.pluginId}': ${outcome.reason}"
                                )
                                plugin.copy(
                                    enabled = false,
                                    lastError = outcome.reason
                                )
                            }
                        }
                    }
                }

                val updatedSnapshot = snapshot.copy(plugins = updatedPlugins)
                if (updatedSnapshot != initialSnapshot) {
                    preferencesStore.saveSnapshot(updatedSnapshot)
                }
                BridgeLog.d(
                    "CloudStreamPluginMgr",
                    "Startup init complete: loaded=${pluginLoader.getLoadedPlugins().map { it.pluginId }}, activeApis=${CloudStreamProviderRegistry.allApis().map { it.name }}"
                )
                publishState(updatedSnapshot)
            } finally {
                initialized = true
                initCompleted.complete(Unit)
            }
        }
    }

    /**
     * Syncs built-in repositories in the background on startup (or after restoring) and
     * downloads/enables compatible active plugins automatically when configured.
     */
    suspend fun syncAndActivateBuiltInRepositoriesIfNeeded() {
        ensureInitialized()
        if (normalizedBuiltInSpecs.isEmpty()) return

        builtInSyncMutex.withLock {
            for ((normalizedUrl, spec) in normalizedBuiltInSpecs) {
                val preCheck = stateMutex.withLock {
                    val snapshot = ensureLoadedSnapshot()
                    val wasRemoved = snapshot.removedBuiltInRepoUrls.any {
                        it.equals(normalizedUrl, ignoreCase = true)
                    }
                    val repo = snapshot.repositories.firstOrNull {
                        it.url.equals(normalizedUrl, ignoreCase = true)
                    }
                    val hasRepoPlugins = snapshot.plugins.any {
                        it.repoUrl.equals(normalizedUrl, ignoreCase = true)
                    }
                    Triple(snapshot, repo, wasRemoved to hasRepoPlugins)
                }

                val snapshotBeforeSync = preCheck.first
                val repoBeforeSync = preCheck.second
                val (wasRemoved, hasRepoPlugins) = preCheck.third

                if (wasRemoved || repoBeforeSync == null || !repoBeforeSync.enabled) {
                    continue
                }

                val needsSync = repoBeforeSync.lastSyncedAtMs == 0L || !hasRepoPlugins
                val alreadyAutoActivated = snapshotBeforeSync.autoActivatedBuiltInRepoUrls.any {
                    it.equals(normalizedUrl, ignoreCase = true)
                }

                if (!needsSync && (!spec.autoEnableCompatiblePlugins || alreadyAutoActivated || !repoBeforeSync.consentGranted)) {
                    continue
                }

                if (needsSync) {
                    val syncOutcome = syncRepository(normalizedUrl)
                    if (syncOutcome.isFailure) {
                        BridgeLog.w(
                            "CloudStreamPluginMgr",
                            "Built-in repo sync deferred for $normalizedUrl: ${syncOutcome.exceptionOrNull()?.message}"
                        )
                        continue
                    }
                }

                if (!spec.autoEnableCompatiblePlugins) continue

                val activationPrep = stateMutex.withLock {
                    val current = ensureLoadedSnapshot()
                    val stillRemoved = current.removedBuiltInRepoUrls.any {
                        it.equals(normalizedUrl, ignoreCase = true)
                    }
                    val currentRepo = current.repositories.firstOrNull {
                        it.url.equals(normalizedUrl, ignoreCase = true)
                    }
                    val alreadyDone = current.autoActivatedBuiltInRepoUrls.any {
                        it.equals(normalizedUrl, ignoreCase = true)
                    }
                    if (stillRemoved || currentRepo == null || !currentRepo.enabled || !currentRepo.consentGranted || alreadyDone) {
                        null
                    } else {
                        val candidates = current.plugins.filter { plugin ->
                            plugin.repoUrl.equals(normalizedUrl, ignoreCase = true) &&
                                plugin.status != 0 &&
                                (plugin.apiVersion <= 0 || plugin.apiVersion <= CloudStreamRuntimeHost.HOST_API_VERSION)
                        }
                        currentRepo to candidates
                    }
                } ?: continue

                val (activeRepo, candidates) = activationPrep
                if (candidates.isEmpty()) {
                    stateMutex.withLock {
                        val current = ensureLoadedSnapshot()
                        if (current.repositories.any { it.url.equals(normalizedUrl, ignoreCase = true) }) {
                            val updated = current.copy(
                                autoActivatedBuiltInRepoUrls = (current.autoActivatedBuiltInRepoUrls + normalizedUrl)
                                    .distinctBy { it.lowercase() }
                            )
                            preferencesStore.saveSnapshot(updated)
                            publishState(updated)
                        }
                    }
                    continue
                }

                _state.value = _state.value.copy(
                    isBusy = true,
                    lastError = null,
                    statusMessage = "${activeRepo.name} eklentileri hazırlanıyor (${candidates.size})..."
                )

                var successCount = 0
                var failureCount = 0
                var abortedByUser = false

                for (candidate in candidates) {
                    val stillAllowed = stateMutex.withLock {
                        val current = ensureLoadedSnapshot()
                        val removed = current.removedBuiltInRepoUrls.any {
                            it.equals(normalizedUrl, ignoreCase = true)
                        }
                        val repoNow = current.repositories.firstOrNull {
                            it.url.equals(normalizedUrl, ignoreCase = true)
                        }
                        !removed && repoNow != null && repoNow.enabled && repoNow.consentGranted
                    }
                    if (!stillAllowed) {
                        abortedByUser = true
                        break
                    }

                    val alreadyLoaded = pluginLoader.isPluginLoaded(candidate.pluginId) && candidate.enabled
                    if (alreadyLoaded) {
                        successCount++
                        continue
                    }

                    when (enablePluginInternal(candidate.pluginId, candidate.repoUrl)) {
                        is PluginLoadOutcome.Success -> successCount++
                        is PluginLoadOutcome.Failure -> failureCount++
                    }
                }

                if (!abortedByUser) {
                    stateMutex.withLock {
                        val latest = ensureLoadedSnapshot()
                        val repoLatest = latest.repositories.firstOrNull {
                            it.url.equals(normalizedUrl, ignoreCase = true)
                        }
                        val removed = latest.removedBuiltInRepoUrls.any {
                            it.equals(normalizedUrl, ignoreCase = true)
                        }
                        if (!removed && repoLatest != null && repoLatest.enabled && repoLatest.consentGranted) {
                            val nextSnapshot = if (successCount > 0) {
                                latest.copy(
                                    autoActivatedBuiltInRepoUrls = (latest.autoActivatedBuiltInRepoUrls + normalizedUrl)
                                        .distinctBy { it.lowercase() }
                                )
                            } else {
                                latest
                            }
                            if (nextSnapshot != latest) {
                                preferencesStore.saveSnapshot(nextSnapshot)
                            }
                            val statusText = when {
                                successCount > 0 && failureCount > 0 ->
                                    "${repoLatest.name} hazır ($successCount eklenti etkinleştirildi, $failureCount atlandı)."
                                successCount > 0 ->
                                    "${repoLatest.name} hazır ($successCount eklenti etkinleştirildi)."
                                else ->
                                    "${repoLatest.name} eşitlendi; eklentiler etkinleştirilemedi."
                            }
                            publishState(
                                snapshot = nextSnapshot,
                                status = statusText,
                                error = if (successCount == 0 && failureCount > 0) {
                                    "Varsayılan depodaki eklentiler yüklenemedi. Eşitle veya tek tek etkinleştirmeyi deneyin."
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    suspend fun restoreBuiltInRepository(repoUrl: String): Result<Unit> {
        ensureInitialized()
        val normalizedUrl = runCatching {
            RepositoryManifestClient.normalizeHttpsUrl(repoUrl)
        }.getOrElse { return Result.failure(it) }

        val spec = normalizedBuiltInSpecs.firstOrNull {
            it.first.equals(normalizedUrl, ignoreCase = true)
        }?.second ?: return Result.failure(IllegalArgumentException("Varsayılan depo tanımı bulunamadı"))

        stateMutex.withLock {
            val current = ensureLoadedSnapshot()
            val now = System.currentTimeMillis()
            val updatedRepos = if (current.repositories.any { it.url.equals(normalizedUrl, ignoreCase = true) }) {
                current.repositories.map {
                    if (it.url.equals(normalizedUrl, ignoreCase = true)) {
                        it.copy(
                            enabled = true,
                            consentGranted = spec.autoGrantConsent || it.consentGranted,
                            consentGrantedAtMs = if (spec.autoGrantConsent && it.consentGrantedAtMs == 0L) now else it.consentGrantedAtMs,
                            isBuiltIn = true,
                            shortCode = it.shortCode ?: spec.shortCode,
                            lastError = null
                        )
                    } else {
                        it
                    }
                }
            } else {
                current.repositories + CloudStreamRepoConfig(
                    url = normalizedUrl,
                    name = spec.name,
                    description = spec.description,
                    enabled = true,
                    consentGranted = spec.autoGrantConsent,
                    consentGrantedAtMs = if (spec.autoGrantConsent) now else 0L,
                    isBuiltIn = true,
                    shortCode = spec.shortCode
                )
            }
            val next = current.copy(
                repositories = updatedRepos,
                seededBuiltInRepoUrls = (current.seededBuiltInRepoUrls + normalizedUrl).distinctBy { it.lowercase() },
                removedBuiltInRepoUrls = current.removedBuiltInRepoUrls.filterNot {
                    it.equals(normalizedUrl, ignoreCase = true)
                },
                autoActivatedBuiltInRepoUrls = current.autoActivatedBuiltInRepoUrls.filterNot {
                    it.equals(normalizedUrl, ignoreCase = true)
                }
            )
            preferencesStore.saveSnapshot(next)
            publishState(next, status = "${spec.name} geri yükleniyor...")
        }

        syncAndActivateBuiltInRepositoriesIfNeeded()
        return Result.success(Unit)
    }

    suspend fun addRepository(rawUrl: String): Result<CloudStreamRepoConfig> = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        val trimmedInput = rawUrl.trim()
        val isShortCodeInput = manifestClient.looksLikeShortCode(trimmedInput)
        _state.value = _state.value.copy(
            isBusy = true,
            lastError = null,
            statusMessage = if (isShortCodeInput) {
                "Kısa kod çözümleniyor: $trimmedInput..."
            } else {
                "Depo okunuyor..."
            }
        )

        val resolved = manifestClient.resolveRepositoryInput(trimmedInput).getOrElse { err ->
            val msg = err.message ?: "Geçersiz HTTPS depo adresi veya kısa kod"
            publishState(current, error = msg)
            return Result.failure(err)
        }
        val normalizedUrl = resolved.resolvedUrl

        if (current.repositories.any { it.url.equals(normalizedUrl, ignoreCase = true) }) {
            val msg = if (!resolved.shortCode.isNullOrBlank()) {
                "Kısa kod '${resolved.shortCode}' deposu zaten ekli ($normalizedUrl)."
            } else {
                "Bu CloudStream deposu zaten ekli."
            }
            publishState(current, status = msg)
            return Result.failure(IllegalStateException(msg))
        }

        val builtInSpec = normalizedBuiltInSpecs.firstOrNull {
            it.first.equals(normalizedUrl, ignoreCase = true)
        }?.second

        _state.value = _state.value.copy(isBusy = true, lastError = null, statusMessage = "Depo okunuyor...")
        val syncResult = manifestClient.syncRepository(normalizedUrl)
        return syncResult.fold(
            onSuccess = { synced ->
                val now = System.currentTimeMillis()
                val newRepo = CloudStreamRepoConfig(
                    url = synced.repoUrl,
                    name = synced.manifest.name,
                    description = synced.manifest.description.orEmpty(),
                    manifestVersion = synced.manifest.manifestVersion,
                    pluginListUrls = synced.manifest.pluginLists,
                    enabled = true,
                    consentGranted = false,
                    consentGrantedAtMs = 0L,
                    lastSyncedAtMs = now,
                    lastError = synced.errors.firstOrNull(),
                    isBuiltIn = builtInSpec != null,
                    shortCode = resolved.shortCode
                )
                val mergedPlugins = mergeRemotePlugins(
                    existingPlugins = current.plugins,
                    repoUrl = synced.repoUrl,
                    remotePlugins = synced.aggregatedPlugins,
                    now = now
                )
                val nextSnapshot = current.copy(
                    repositories = current.repositories + newRepo,
                    plugins = mergedPlugins,
                    seededBuiltInRepoUrls = if (builtInSpec != null) {
                        (current.seededBuiltInRepoUrls + synced.repoUrl).distinctBy { it.lowercase() }
                    } else {
                        current.seededBuiltInRepoUrls
                    },
                    removedBuiltInRepoUrls = current.removedBuiltInRepoUrls.filterNot {
                        it.equals(synced.repoUrl, ignoreCase = true)
                    }
                )
                preferencesStore.saveSnapshot(nextSnapshot)
                val warningSuffix = if (synced.errors.isNotEmpty()) {
                    " (${synced.errors.size} liste atlandı)"
                } else {
                    ""
                }
                val addedStatus = if (!resolved.shortCode.isNullOrBlank()) {
                    "Kısa kod '${resolved.shortCode}' -> ${synced.repoUrl} çözümlendi (${synced.aggregatedPlugins.size} eklenti). Çalıştırmak için depo onayı gerekir.$warningSuffix"
                } else {
                    "${newRepo.name} eklendi (${synced.aggregatedPlugins.size} eklenti). Çalıştırmak için depo onayı gerekir.$warningSuffix"
                }
                publishState(
                    snapshot = nextSnapshot,
                    status = addedStatus
                )
                Result.success(newRepo)
            },
            onFailure = { err ->
                val msg = err.message ?: "Depo manifesti okunamadı"
                publishState(current, error = msg)
                Result.failure(err)
            }
        )
    }

    suspend fun grantRepositoryConsent(repoUrl: String) = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        val now = System.currentTimeMillis()
        val updatedRepos = current.repositories.map { repo ->
            if (repo.url.equals(repoUrl, ignoreCase = true)) {
                repo.copy(consentGranted = true, consentGrantedAtMs = now, lastError = null)
            } else {
                repo
            }
        }
        val next = current.copy(repositories = updatedRepos)
        preferencesStore.saveSnapshot(next)
        publishState(next, status = "Depo güvenlik onayı kaydedildi. Artık eklentileri etkinleştirebilirsiniz.")
    }

    suspend fun revokeRepositoryConsent(repoUrl: String) = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        current.plugins
            .filter { it.repoUrl.equals(repoUrl, ignoreCase = true) }
            .forEach { pluginLoader.unloadPlugin(it.pluginId) }

        val updatedRepos = current.repositories.map { repo ->
            if (repo.url.equals(repoUrl, ignoreCase = true)) {
                repo.copy(consentGranted = false, consentGrantedAtMs = 0L)
            } else {
                repo
            }
        }
        val updatedPlugins = current.plugins.map { plugin ->
            if (plugin.repoUrl.equals(repoUrl, ignoreCase = true)) {
                plugin.copy(enabled = false)
            } else {
                plugin
            }
        }
        val next = current.copy(repositories = updatedRepos, plugins = updatedPlugins)
        preferencesStore.saveSnapshot(next)
        publishState(next, status = "Depo güvenlik onayı kaldırıldı ve eklentiler durduruldu.")
    }

    suspend fun toggleRepositoryEnabled(repoUrl: String, enabled: Boolean) = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        if (!enabled) {
            current.plugins
                .filter { it.repoUrl.equals(repoUrl, ignoreCase = true) }
                .forEach { pluginLoader.unloadPlugin(it.pluginId) }
        } else {
            val targetRepo = current.repositories.firstOrNull { it.url.equals(repoUrl, ignoreCase = true) }
            if (targetRepo?.consentGranted == true) {
                current.plugins
                    .filter {
                        it.repoUrl.equals(repoUrl, ignoreCase = true) &&
                            it.enabled &&
                            !it.localFilePath.isNullOrBlank()
                    }
                    .forEach { plugin ->
                        val file = File(plugin.localFilePath!!)
                        if (file.exists()) {
                            pluginLoader.loadPlugin(
                                pluginId = plugin.pluginId,
                                repoUrl = plugin.repoUrl,
                                archiveFile = file,
                                expectedSha256 = plugin.expectedSha256 ?: plugin.actualSha256
                            )
                        }
                    }
            }
        }
        val next = current.copy(
            repositories = current.repositories.map {
                if (it.url.equals(repoUrl, ignoreCase = true)) it.copy(enabled = enabled) else it
            }
        )
        preferencesStore.saveSnapshot(next)
        publishState(next, status = if (enabled) "Depo etkinleştirildi." else "Depo devre dışı bırakıldı.")
    }

    suspend fun syncRepository(repoUrl: String): Result<Unit> = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        val repo = current.repositories.firstOrNull { it.url.equals(repoUrl, ignoreCase = true) }
            ?: return Result.failure(IllegalArgumentException("Depo bulunamadı"))

        _state.value = _state.value.copy(isBusy = true, lastError = null, statusMessage = "${repo.name} eşitleniyor...")
        val outcome = manifestClient.syncRepository(repo.url)
        return outcome.fold(
            onSuccess = { synced ->
                val now = System.currentTimeMillis()
                val updatedRepos = current.repositories.map {
                    if (it.url.equals(repo.url, ignoreCase = true)) {
                        it.copy(
                            name = synced.manifest.name,
                            description = synced.manifest.description.orEmpty(),
                            manifestVersion = synced.manifest.manifestVersion,
                            pluginListUrls = synced.manifest.pluginLists,
                            lastSyncedAtMs = now,
                            lastError = synced.errors.firstOrNull()
                        )
                    } else {
                        it
                    }
                }
                val mergedPlugins = mergeRemotePlugins(
                    existingPlugins = current.plugins,
                    repoUrl = repo.url,
                    remotePlugins = synced.aggregatedPlugins,
                    now = now
                )
                val next = current.copy(repositories = updatedRepos, plugins = mergedPlugins)
                preferencesStore.saveSnapshot(next)
                publishState(
                    snapshot = next,
                    status = "${synced.manifest.name} güncellendi (${synced.aggregatedPlugins.size} eklenti)."
                )
                Result.success(Unit)
            },
            onFailure = { err ->
                val errMsg = err.message ?: "Depo eşitlenemedi"
                val updatedRepos = current.repositories.map {
                    if (it.url.equals(repo.url, ignoreCase = true)) it.copy(lastError = errMsg) else it
                }
                val next = current.copy(repositories = updatedRepos)
                preferencesStore.saveSnapshot(next)
                publishState(next, error = errMsg)
                Result.failure(err)
            }
        )
    }

    suspend fun removeRepository(repoUrl: String) = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        val removedRepo = current.repositories.firstOrNull { it.url.equals(repoUrl, ignoreCase = true) }
        current.plugins
            .filter { it.repoUrl.equals(repoUrl, ignoreCase = true) }
            .forEach { pluginLoader.unloadPlugin(it.pluginId) }
        downloadManager.deleteRepositoryFiles(repoUrl)

        val matchedBuiltInUrl = normalizedBuiltInSpecs.firstOrNull {
            it.first.equals(repoUrl, ignoreCase = true)
        }?.first
        val trackRemovalUrl = matchedBuiltInUrl ?: if (removedRepo?.isBuiltIn == true) removedRepo.url else null

        val next = current.copy(
            repositories = current.repositories.filterNot { it.url.equals(repoUrl, ignoreCase = true) },
            plugins = current.plugins.filterNot { it.repoUrl.equals(repoUrl, ignoreCase = true) },
            removedBuiltInRepoUrls = if (trackRemovalUrl != null) {
                (current.removedBuiltInRepoUrls + trackRemovalUrl).distinctBy { it.lowercase() }
            } else {
                current.removedBuiltInRepoUrls
            },
            autoActivatedBuiltInRepoUrls = current.autoActivatedBuiltInRepoUrls.filterNot {
                it.equals(repoUrl, ignoreCase = true)
            }
        )
        preferencesStore.saveSnapshot(next)
        publishState(next, status = "Depo ve bağlı eklenti dosyaları kaldırıldı.")
    }

    suspend fun enablePlugin(pluginId: String): PluginLoadOutcome =
        enablePluginInternal(pluginId = pluginId, repoUrlFilter = null)

    private suspend fun enablePluginInternal(
        pluginId: String,
        repoUrlFilter: String?
    ): PluginLoadOutcome = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        val plugin = current.plugins.firstOrNull {
            it.pluginId == pluginId &&
                (repoUrlFilter == null || it.repoUrl.equals(repoUrlFilter, ignoreCase = true))
        } ?: return PluginLoadOutcome.Failure(pluginId, "Eklenti metadata kaydı bulunamadı")
        val repo = current.repositories.firstOrNull { it.url.equals(plugin.repoUrl, ignoreCase = true) }
            ?: return PluginLoadOutcome.Failure(pluginId, "Bağlı depo bulunamadı")

        if (!repo.consentGranted) {
            val msg = "Güvenlik onayı verilmeden bu depodaki eklentiler indirilemez ve çalıştırılamaz."
            publishState(current, error = msg)
            return PluginLoadOutcome.Failure(pluginId, msg)
        }
        if (!repo.enabled) {
            val msg = "Bağlı depo devre dışı; önce depoyu etkinleştirin."
            publishState(current, error = msg)
            return PluginLoadOutcome.Failure(pluginId, msg)
        }
        if (plugin.apiVersion > CloudStreamRuntimeHost.HOST_API_VERSION && plugin.apiVersion > 0) {
            val msg = "Eklenti API sürümü (${plugin.apiVersion}) uyumsuz."
            val next = updatePluginEntry(current, pluginId) { it.copy(enabled = false, lastError = msg) }
            preferencesStore.saveSnapshot(next)
            publishState(next, error = msg)
            return PluginLoadOutcome.Failure(pluginId, msg)
        }

        val remoteMeta = latestRemoteMetadataByKey[pluginKey(plugin.repoUrl, plugin.pluginId)]
        val needsDownload = plugin.localFilePath.isNullOrBlank() ||
            !File(plugin.localFilePath).exists() ||
            (remoteMeta != null && remoteMeta.version > plugin.version)

        _state.value = _state.value.copy(
            isBusy = true,
            lastError = null,
            statusMessage = if (needsDownload) "${plugin.name} indiriliyor..." else "${plugin.name} yükleniyor..."
        )

        var workingPlugin = plugin
        if (needsDownload) {
            val downloadUrl = remoteMeta?.url ?: plugin.downloadUrl
            val expectedSha = remoteMeta?.effectiveSha256 ?: plugin.expectedSha256
            val artifact = downloadManager.downloadAndVerify(
                repoUrl = plugin.repoUrl,
                pluginId = plugin.pluginId,
                downloadUrl = downloadUrl,
                expectedSha256 = expectedSha
            ).getOrElse { err ->
                val reason = err.message ?: "Eklenti indirilemedi veya doğrulanamadı"
                val next = updatePluginEntry(current, pluginId) { it.copy(enabled = false, lastError = reason) }
                preferencesStore.saveSnapshot(next)
                publishState(next, error = reason)
                return PluginLoadOutcome.Failure(pluginId, reason, err)
            }
            workingPlugin = workingPlugin.copy(
                downloadUrl = downloadUrl,
                version = remoteMeta?.version ?: artifact.manifest.version,
                apiVersion = artifact.manifest.apiVersion,
                expectedSha256 = expectedSha,
                actualSha256 = artifact.sha256,
                localFilePath = artifact.archiveFile.absolutePath,
                fileSize = artifact.byteSize,
                lastUpdatedAtMs = System.currentTimeMillis()
            )
        }

        val archiveFile = File(workingPlugin.localFilePath!!)
        val outcome = pluginLoader.loadPlugin(
            pluginId = workingPlugin.pluginId,
            repoUrl = workingPlugin.repoUrl,
            archiveFile = archiveFile,
            expectedSha256 = workingPlugin.expectedSha256 ?: workingPlugin.actualSha256
        )

        return when (outcome) {
            is PluginLoadOutcome.Success -> {
                val updated = workingPlugin.copy(
                    enabled = true,
                    actualSha256 = outcome.instance.sha256,
                    lastError = null
                )
                val next = updatePluginEntry(current, pluginId) { updated }
                preferencesStore.saveSnapshot(next)
                publishState(
                    snapshot = next,
                    status = "${updated.name} etkinleştirildi (${outcome.instance.registeredProviders.size} sağlayıcı)."
                )
                outcome
            }
            is PluginLoadOutcome.Failure -> {
                val updated = workingPlugin.copy(enabled = false, lastError = outcome.reason)
                val next = updatePluginEntry(current, pluginId) { updated }
                preferencesStore.saveSnapshot(next)
                publishState(next, error = outcome.reason)
                outcome
            }
        }
    }

    suspend fun disablePlugin(pluginId: String) = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        pluginLoader.unloadPlugin(pluginId)
        val next = updatePluginEntry(current, pluginId) { it.copy(enabled = false, lastError = null) }
        preferencesStore.saveSnapshot(next)
        publishState(next, status = "Eklenti devre dışı bırakıldı.")
    }

    suspend fun uninstallPlugin(pluginId: String) = stateMutex.withLock {
        val current = ensureLoadedSnapshot()
        val existing = current.plugins.firstOrNull { it.pluginId == pluginId }
        pluginLoader.unloadPlugin(pluginId)
        downloadManager.deletePluginFile(existing?.localFilePath)
        val next = updatePluginEntry(current, pluginId) {
            it.copy(
                enabled = false,
                localFilePath = null,
                actualSha256 = null,
                lastError = null
            )
        }
        preferencesStore.saveSnapshot(next)
        publishState(next, status = "Yerel .cs3 dosyası kaldırıldı.")
    }

    suspend fun updatePlugin(pluginId: String): PluginLoadOutcome {
        val outcome = enablePlugin(pluginId)
        if (outcome is PluginLoadOutcome.Success) {
            stateMutex.withLock {
                val current = ensureLoadedSnapshot()
                publishState(current, status = "${outcome.instance.manifest.name} güncellendi.")
            }
        }
        return outcome
    }

    private suspend fun ensureLoadedSnapshot(): CloudStreamPluginPreferencesSnapshot =
        preferencesStore.loadSnapshot()

    private fun mergeRemotePlugins(
        existingPlugins: List<CloudStreamInstalledPluginConfig>,
        repoUrl: String,
        remotePlugins: List<CloudStreamPluginMetadata>,
        now: Long
    ): List<CloudStreamInstalledPluginConfig> {
        val existingByKey = existingPlugins.associateBy { pluginKey(it.repoUrl, it.pluginId) }.toMutableMap()
        val result = existingPlugins
            .filterNot { it.repoUrl.equals(repoUrl, ignoreCase = true) }
            .toMutableList()

        for (meta in remotePlugins) {
            val id = meta.effectiveId
            val key = pluginKey(repoUrl, id)
            latestRemoteMetadataByKey[key] = meta
            val prev = existingByKey[key]
            val merged = if (prev == null) {
                CloudStreamInstalledPluginConfig(
                    pluginId = id,
                    repoUrl = repoUrl,
                    name = meta.name,
                    internalName = meta.internalName,
                    downloadUrl = meta.url,
                    version = meta.version,
                    apiVersion = meta.apiVersion,
                    authors = meta.authors,
                    language = meta.language,
                    description = meta.description,
                    tvTypes = meta.tvTypes,
                    status = meta.status,
                    fileSize = meta.fileSize,
                    expectedSha256 = meta.effectiveSha256,
                    enabled = false,
                    lastUpdatedAtMs = now
                )
            } else {
                prev.copy(
                    name = meta.name,
                    internalName = meta.internalName,
                    downloadUrl = meta.url,
                    // Preserve installed file version if already on disk so UI can display available update badge
                    version = if (!prev.localFilePath.isNullOrBlank()) prev.version else meta.version,
                    apiVersion = meta.apiVersion,
                    authors = meta.authors,
                    language = meta.language,
                    description = meta.description,
                    tvTypes = meta.tvTypes,
                    status = meta.status,
                    fileSize = meta.fileSize ?: prev.fileSize,
                    expectedSha256 = meta.effectiveSha256 ?: prev.expectedSha256
                )
            }
            result += merged
        }
        return result.sortedWith(compareBy({ it.repoUrl.lowercase() }, { it.name.lowercase() }))
    }

    private fun updatePluginEntry(
        snapshot: CloudStreamPluginPreferencesSnapshot,
        pluginId: String,
        transform: (CloudStreamInstalledPluginConfig) -> CloudStreamInstalledPluginConfig
    ): CloudStreamPluginPreferencesSnapshot =
        snapshot.copy(
            plugins = snapshot.plugins.map { if (it.pluginId == pluginId) transform(it) else it }
        )

    private fun seedBuiltInRepositoriesIfNeeded(
        snapshot: CloudStreamPluginPreferencesSnapshot
    ): CloudStreamPluginPreferencesSnapshot {
        if (normalizedBuiltInSpecs.isEmpty()) return snapshot

        var updatedRepos = snapshot.repositories
        var updatedSeeded = snapshot.seededBuiltInRepoUrls
        val removedSet = snapshot.removedBuiltInRepoUrls.map { it.lowercase() }.toSet()
        val now = System.currentTimeMillis()

        for ((normalizedUrl, spec) in normalizedBuiltInSpecs) {
            if (normalizedUrl.lowercase() in removedSet) continue

            val existing = updatedRepos.firstOrNull { it.url.equals(normalizedUrl, ignoreCase = true) }
            val alreadySeeded = updatedSeeded.any { it.equals(normalizedUrl, ignoreCase = true) }

            if (existing != null) {
                val missingBuiltInMeta = !existing.isBuiltIn ||
                    (existing.shortCode == null && spec.shortCode != null) ||
                    (!alreadySeeded && spec.autoGrantConsent && !existing.consentGranted)
                if (missingBuiltInMeta) {
                    updatedRepos = updatedRepos.map {
                        if (it.url.equals(normalizedUrl, ignoreCase = true)) {
                            it.copy(
                                isBuiltIn = true,
                                shortCode = it.shortCode ?: spec.shortCode,
                                consentGranted = it.consentGranted || (!alreadySeeded && spec.autoGrantConsent),
                                consentGrantedAtMs = if (!it.consentGranted && !alreadySeeded && spec.autoGrantConsent) {
                                    now
                                } else {
                                    it.consentGrantedAtMs
                                }
                            )
                        } else {
                            it
                        }
                    }
                }
                if (!alreadySeeded) {
                    updatedSeeded = (updatedSeeded + normalizedUrl).distinctBy { it.lowercase() }
                }
            } else if (!alreadySeeded) {
                updatedRepos = updatedRepos + CloudStreamRepoConfig(
                    url = normalizedUrl,
                    name = spec.name,
                    description = spec.description,
                    enabled = true,
                    consentGranted = spec.autoGrantConsent,
                    consentGrantedAtMs = if (spec.autoGrantConsent) now else 0L,
                    isBuiltIn = true,
                    shortCode = spec.shortCode
                )
                updatedSeeded = (updatedSeeded + normalizedUrl).distinctBy { it.lowercase() }
            }
        }

        return if (updatedRepos != snapshot.repositories || updatedSeeded != snapshot.seededBuiltInRepoUrls) {
            snapshot.copy(
                repositories = updatedRepos,
                seededBuiltInRepoUrls = updatedSeeded
            )
        } else {
            snapshot
        }
    }

    private fun publishState(
        snapshot: CloudStreamPluginPreferencesSnapshot,
        status: String? = null,
        error: String? = null
    ) {
        val loadedIds = pluginLoader.getLoadedPlugins().map { it.pluginId }.toSet()
        val updates = buildMap {
            snapshot.plugins.forEach { installed ->
                val remote = latestRemoteMetadataByKey[pluginKey(installed.repoUrl, installed.pluginId)]
                if (remote != null && !installed.localFilePath.isNullOrBlank() && remote.version > installed.version) {
                    put(installed.pluginId, remote.version)
                }
            }
        }
        val restorable = normalizedBuiltInSpecs
            .filter { (url, _) ->
                snapshot.repositories.none { it.url.equals(url, ignoreCase = true) }
            }
            .map { it.second }

        _state.value = CloudStreamManagerUiState(
            repositories = snapshot.repositories,
            plugins = snapshot.plugins,
            loadedPluginIds = loadedIds,
            availableUpdatesByPluginId = updates,
            restorableBuiltInRepos = restorable,
            shortCodePresets = manifestClient.getShortCodePresets(),
            isBusy = false,
            statusMessage = status,
            lastError = error
        )
    }

    private fun pluginKey(repoUrl: String, pluginId: String): String =
        "${repoUrl.trim().lowercase()}|$pluginId"
}
