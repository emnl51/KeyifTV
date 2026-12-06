package com.cinandro.tv.data.plugin

import com.cinandro.tv.data.local.CinandroDao
import com.cinandro.tv.data.local.RepoCatalogPluginEntity
import com.cinandro.tv.data.local.RepoSourceEntity
import com.cinandro.tv.data.local.RepositoryEntity
import com.cinandro.tv.data.local.SourceRepositoryEntity
import com.cinandro.tv.data.remote.CloudStreamRepoClient
import com.cinandro.tv.data.remote.FetchedCloudStreamRepo
import com.cinandro.tv.domain.model.RepoConnectionTestResult
import com.cinandro.tv.domain.model.SourceRepository
import com.cinandro.tv.plugin.api.PluginCatalogEntry
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RepositoryManager(
    private val dao: CinandroDao,
    private val repoClient: CloudStreamRepoClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeRepositories(): Flow<List<SourceRepository>> =
        dao.observeRepositories().map { list -> list.map { it.toDomain() } }

    fun observeCatalogPlugins(): Flow<List<PluginCatalogEntry>> =
        dao.observeAllCatalogPlugins().map { list -> list.map { it.toDomain() } }

    suspend fun testRepositoryConnection(rawInput: String): RepoConnectionTestResult =
        withContext(Dispatchers.IO) {
            val settings = dao.getPluginSettingsOnce()?.toDomain()
            val httpsOnly = settings?.httpsOnly ?: true
            repoClient.testConnection(rawInput, enforceHttps = httpsOnly)
        }

    suspend fun addRepository(rawInput: String): Result<SourceRepository> =
        withContext(Dispatchers.IO) {
            val settings = dao.getPluginSettingsOnce()?.toDomain()
            val httpsOnly = settings?.httpsOnly ?: true
            val fetched = repoClient.fetchRepository(rawInput, enforceHttps = httpsOnly)
                .getOrElse { return@withContext Result.failure(it) }

            val repoId = buildStableId(fetched.resolvedRepoUrl)
            persistFetchedRepo(
                repoId = repoId,
                inputOrShortcode = rawInput.trim(),
                fetched = fetched
            )
            val saved = dao.getRepositoryById(repoId)?.toDomain()
                ?: SourceRepository(
                    repoId = repoId,
                    inputOrShortcode = rawInput.trim(),
                    resolvedRepoUrl = fetched.resolvedRepoUrl,
                    name = fetched.name,
                    description = fetched.description,
                    lastSyncedAtMs = System.currentTimeMillis(),
                    lastError = null,
                    manifestVersion = fetched.manifestVersion,
                    isConnected = true,
                    pluginCount = fetched.plugins.size
                )
            Result.success(saved)
        }

    suspend fun refreshRepository(repoId: String): Result<Int> =
        withContext(Dispatchers.IO) {
            val existing = dao.getRepositoryById(repoId)
                ?: dao.getSourceRepositoryById(repoId)?.let { legacy ->
                    RepositoryEntity(
                        repoId = legacy.repoId,
                        inputOrShortcode = legacy.inputOrShortcode,
                        resolvedRepoUrl = legacy.resolvedRepoUrl,
                        name = legacy.name,
                        description = legacy.description,
                        manifestVersion = 1,
                        pluginListsJson = "[]",
                        lastSyncedAtMs = legacy.lastSyncedAtMs,
                        lastError = legacy.lastError,
                        isConnected = legacy.lastError.isNullOrBlank(),
                        pluginCount = 0
                    )
                }
                ?: return@withContext Result.failure(IllegalStateException("Repository bulunamadı."))

            val settings = dao.getPluginSettingsOnce()?.toDomain()
            val httpsOnly = settings?.httpsOnly ?: true
            repoClient.fetchRepository(existing.resolvedRepoUrl, enforceHttps = httpsOnly).fold(
                onSuccess = { fetched ->
                    persistFetchedRepo(
                        repoId = repoId,
                        inputOrShortcode = existing.inputOrShortcode,
                        fetched = fetched
                    )
                    Result.success(fetched.plugins.size)
                },
                onFailure = { err ->
                    val errMsg = err.message ?: "Yenileme başarısız"
                    dao.upsertRepository(
                        existing.copy(lastError = errMsg, isConnected = false)
                    )
                    dao.getSourceRepositoryById(repoId)?.let { legacy ->
                        dao.upsertSourceRepository(legacy.copy(lastError = errMsg))
                    }
                    Result.failure(err)
                }
            )
        }

    suspend fun refreshAllRepositories(): Result<Int> = withContext(Dispatchers.IO) {
        val repos = dao.getRepositoriesOnce()
        var refreshedCount = 0
        var lastError: Throwable? = null
        repos.forEach { repo ->
            refreshRepository(repo.repoId).fold(
                onSuccess = { refreshedCount += it },
                onFailure = { lastError = it }
            )
        }
        if (lastError != null && refreshedCount == 0 && repos.isNotEmpty()) {
            Result.failure(lastError!!)
        } else {
            Result.success(refreshedCount)
        }
    }

    suspend fun removeRepository(repoId: String) = withContext(Dispatchers.IO) {
        dao.deleteCatalogPluginsByRepo(repoId)
        dao.deleteRepository(repoId)
        dao.deleteRepoSourcesByRepo(repoId)
        dao.deleteSourceRepository(repoId)
    }

    private suspend fun persistFetchedRepo(
        repoId: String,
        inputOrShortcode: String,
        fetched: FetchedCloudStreamRepo
    ) {
        val now = System.currentTimeMillis()
        val repoEntity = RepositoryEntity(
            repoId = repoId,
            inputOrShortcode = inputOrShortcode,
            resolvedRepoUrl = fetched.resolvedRepoUrl,
            name = fetched.name,
            description = fetched.description,
            manifestVersion = fetched.manifestVersion,
            pluginListsJson = json.encodeToString(fetched.pluginLists),
            lastSyncedAtMs = now,
            lastError = null,
            isConnected = true,
            pluginCount = fetched.plugins.size
        )

        val catalogEntities = fetched.plugins.map { p ->
            RepoCatalogPluginEntity.fromDomain(
                PluginCatalogEntry(
                    id = "${repoId}_${buildStableId(p.internalKey)}",
                    repoId = repoId,
                    repoName = fetched.name,
                    name = p.name,
                    version = p.version,
                    description = p.description,
                    authors = p.authors,
                    language = p.languagesLabel,
                    iconUrl = p.iconUrl,
                    pluginUrl = p.pluginUrl,
                    fileSize = p.fileSize,
                    fileHash = p.fileHash,
                    apiVersion = p.apiVersion,
                    status = p.statusCode,
                    tvTypes = p.tvTypesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                    derivedSiteUrl = p.derivedSiteUrl
                )
            )
        }

        dao.upsertRepository(repoEntity)
        dao.deleteCatalogPluginsByRepo(repoId)
        dao.upsertCatalogPlugins(catalogEntities)

        // Keep legacy SourceRepositoryEntity & RepoSourceEntity synchronized
        val existingSources = dao.getRepoSourcesForRepoOnce(repoId).associateBy { it.sourceId }
        var nextSortOrder = dao.getMaxRepoSourceSortOrder() + 1
        val legacyRepo = SourceRepositoryEntity(
            repoId = repoId,
            inputOrShortcode = inputOrShortcode,
            resolvedRepoUrl = fetched.resolvedRepoUrl,
            name = fetched.name,
            description = fetched.description,
            lastSyncedAtMs = now,
            lastError = null
        )
        val legacySources = fetched.plugins.map { plugin ->
            val sourceId = "${repoId}_${buildStableId(plugin.internalKey)}"
            val existing = existingSources[sourceId]
            val order = existing?.sortOrder ?: nextSortOrder++
            RepoSourceEntity(
                sourceId = sourceId,
                repoId = repoId,
                repoName = fetched.name,
                name = plugin.name,
                description = plugin.description,
                iconUrl = plugin.iconUrl,
                languagesLabel = plugin.languagesLabel,
                tvTypesCsv = plugin.tvTypesCsv,
                pluginUrl = plugin.pluginUrl,
                derivedSiteUrl = plugin.derivedSiteUrl,
                customUrlTemplate = existing?.customUrlTemplate.orEmpty(),
                statusCode = plugin.statusCode,
                isEnabled = existing?.isEnabled ?: (plugin.statusCode != 0),
                sortOrder = order
            )
        }
        dao.upsertSourceRepository(legacyRepo)
        dao.deleteRepoSourcesByRepo(repoId)
        dao.upsertRepoSources(legacySources)
    }

    private fun buildStableId(raw: String): String {
        val normalized = raw.trim().lowercase()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
