package com.keyif.tv.cloudstream

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout

/**
 * Searches active CloudStream providers in bounded parallel batches and emits results progressively
 * as each provider finishes — without waiting for slower providers or letting one failure abort others.
 * Only executes `MainAPI.search(...)`; `load()` / `loadLinks()` are deferred until user selection.
 */
class CloudStreamSearchCoordinator(
    private val providersSupplier: () -> List<MainAPI> = { CloudStreamProviderRegistry.allApis() },
    concurrencyLimit: Int = DEFAULT_CONCURRENCY,
    private val providerTimeoutMs: Long = DEFAULT_PROVIDER_TIMEOUT_MS
) {
    private val tag = "CloudStreamSearch"
    private val maxConcurrentProviders = concurrencyLimit.coerceIn(1, MAX_CONCURRENCY)

    fun searchProgressively(
        searchId: String,
        context: TmdbSearchContext
    ): Flow<ProviderSearchEvent> = channelFlow {
        val allRegistered = providersSupplier()
        val compatibleProviders = allRegistered
            .filter { ProviderResultMatcher.isProviderCompatible(it, context.mediaTypeRaw) }

        BridgeLog.d(
            tag,
            "searchProgressively: searchId=$searchId tmdbId=${context.tmdbId} media=${context.mediaTypeRaw} " +
                "S${context.season}E${context.episode} registered=${allRegistered.map { it.name }} " +
                "compatible=${compatibleProviders.map { it.name }}"
        )

        if (compatibleProviders.isEmpty()) {
            return@channelFlow
        }

        val semaphore = Semaphore(permits = maxConcurrentProviders)
        supervisorScope {
            compatibleProviders.forEach { provider ->
                launch {
                    semaphore.withPermit {
                        executeProviderSearch(
                            searchId = searchId,
                            provider = provider,
                            context = context,
                            emitEvent = { send(it) }
                        )
                    }
                }
            }
        }
    }

    fun retrySingleProvider(
        searchId: String,
        providerName: String,
        context: TmdbSearchContext
    ): Flow<ProviderSearchEvent> = channelFlow {
        val provider = providersSupplier().firstOrNull {
            it.name.equals(providerName, ignoreCase = true)
        }
        if (provider == null) {
            BridgeLog.w(tag, "retrySingleProvider: provider '$providerName' is not active")
            send(
                ProviderSearchEvent.Error(
                    searchId = searchId,
                    providerId = providerName,
                    providerName = providerName,
                    errorMessage = "Sağlayıcı artık etkin değil",
                    latencyMs = 0L
                )
            )
            return@channelFlow
        }
        executeProviderSearch(
            searchId = searchId,
            provider = provider,
            context = context,
            emitEvent = { send(it) }
        )
    }

    private suspend fun executeProviderSearch(
        searchId: String,
        provider: MainAPI,
        context: TmdbSearchContext,
        emitEvent: suspend (ProviderSearchEvent) -> Unit
    ) {
        val providerId = provider.name
        val startMs = System.currentTimeMillis()
        emitEvent(
            ProviderSearchEvent.Started(
                searchId = searchId,
                providerId = providerId,
                providerName = provider.name
            )
        )

        val primaryQueries = buildPrimaryQueries(context)
        val fallbackQueries = buildFallbackQueries(context, primaryQueries)

        if (primaryQueries.isEmpty() && fallbackQueries.isEmpty()) {
            BridgeLog.w(tag, "provider=${provider.name} skipped: no non-blank search queries")
            emitEvent(ProviderSearchEvent.Empty(searchId, providerId, provider.name, 0L))
            emitEvent(ProviderSearchEvent.Completed(searchId, providerId, provider.name, 0))
            return
        }

        try {
            val rawResponses = withTimeout(providerTimeoutMs) {
                val combined = mutableListOf<SearchResponse>()
                for (q in primaryQueries) {
                    val found = invokeProviderSearch(provider, q)
                    BridgeLog.d(
                        tag,
                        "provider=${provider.name} primaryQueryLen=${q.length} rawCount=${found.size}"
                    )
                    combined.addAll(found)
                    val strictNow = ProviderResultMatcher.matchAndRank(
                        provider = provider,
                        context = context,
                        rawResponses = combined,
                        allowRawFallback = false
                    )
                    if (strictNow.hasStrictMatch) {
                        break
                    }
                }

                if (combined.isEmpty() && fallbackQueries.isNotEmpty()) {
                    for (q in fallbackQueries) {
                        val found = invokeProviderSearch(provider, q)
                        BridgeLog.d(
                            tag,
                            "provider=${provider.name} fallbackQueryLen=${q.length} rawCount=${found.size}"
                        )
                        combined.addAll(found)
                        if (found.isNotEmpty()) {
                            break
                        }
                    }
                }
                combined
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val matchedBatch = ProviderResultMatcher.matchAndRank(
                provider = provider,
                context = context,
                rawResponses = rawResponses,
                allowRawFallback = true
            )

            BridgeLog.d(
                tag,
                "provider=${provider.name} finished: rawTotal=${rawResponses.size} " +
                    "emitted=${matchedBatch.results.size} strict=${matchedBatch.hasStrictMatch} " +
                    "ambiguous=${matchedBatch.isAmbiguous} latencyMs=$elapsedMs"
            )

            when {
                matchedBatch.results.isEmpty() -> {
                    emitEvent(
                        ProviderSearchEvent.Empty(
                            searchId = searchId,
                            providerId = providerId,
                            providerName = provider.name,
                            latencyMs = elapsedMs
                        )
                    )
                }
                matchedBatch.results.size == 1 && !matchedBatch.isAmbiguous -> {
                    emitEvent(
                        ProviderSearchEvent.ResultFound(
                            searchId = searchId,
                            providerId = providerId,
                            providerName = provider.name,
                            result = matchedBatch.results.first(),
                            latencyMs = elapsedMs
                        )
                    )
                }
                else -> {
                    emitEvent(
                        ProviderSearchEvent.MultipleResults(
                            searchId = searchId,
                            providerId = providerId,
                            providerName = provider.name,
                            results = matchedBatch.results,
                            ambiguous = matchedBatch.isAmbiguous,
                            latencyMs = elapsedMs
                        )
                    )
                }
            }

            emitEvent(
                ProviderSearchEvent.Completed(
                    searchId = searchId,
                    providerId = providerId,
                    providerName = provider.name,
                    totalMatches = matchedBatch.results.size
                )
            )
        } catch (tce: TimeoutCancellationException) {
            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            BridgeLog.w(tag, "provider=${provider.name} timeout after ${elapsedMs}ms")
            emitEvent(
                ProviderSearchEvent.Error(
                    searchId = searchId,
                    providerId = providerId,
                    providerName = provider.name,
                    errorMessage = "Zaman aşımı (${providerTimeoutMs / 1000} sn): ${tce.message ?: "Yanıt gecikti"}",
                    latencyMs = elapsedMs
                )
            )
            emitEvent(ProviderSearchEvent.Completed(searchId, providerId, provider.name, 0))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val safeError = t.message?.take(120) ?: t.javaClass.simpleName
            BridgeLog.e(tag, "provider=${provider.name} failed in ${elapsedMs}ms: $safeError", t)
            emitEvent(
                ProviderSearchEvent.Error(
                    searchId = searchId,
                    providerId = providerId,
                    providerName = provider.name,
                    errorMessage = safeError,
                    latencyMs = elapsedMs
                )
            )
            emitEvent(ProviderSearchEvent.Completed(searchId, providerId, provider.name, 0))
        }
    }

    private suspend fun invokeProviderSearch(
        provider: MainAPI,
        query: String
    ): List<SearchResponse> {
        // Prefer CloudStream v2 search(query, page = 1). MainAPI's default delegates to search(query),
        // so both override styles work in a single call.
        return try {
            provider.search(query, 1)?.items.orEmpty()
        } catch (_: NotImplementedError) {
            provider.search(query).orEmpty()
        }
    }

    private fun buildPrimaryQueries(context: TmdbSearchContext): List<String> {
        return listOf(context.title.trim(), context.originalTitle.trim())
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    private fun buildFallbackQueries(
        context: TmdbSearchContext,
        alreadyPlanned: List<String>
    ): List<String> {
        val seen = alreadyPlanned.map { it.lowercase() }.toMutableSet()
        val out = mutableListOf<String>()
        for (raw in listOf(context.title, context.originalTitle)) {
            val cleanedYear = raw.replace(YEAR_SUFFIX_REGEX, "").trim()
            if (cleanedYear.length >= 2 && seen.add(cleanedYear.lowercase())) {
                out += cleanedYear
            }
            val beforeSeparator = cleanedYear
                .substringBefore(':')
                .substringBefore(" - ")
                .trim()
            if (beforeSeparator.length >= 3 && seen.add(beforeSeparator.lowercase())) {
                out += beforeSeparator
            }
        }
        return out
    }

    companion object {
        const val DEFAULT_CONCURRENCY = 3
        const val MAX_CONCURRENCY = 4
        const val DEFAULT_PROVIDER_TIMEOUT_MS = 20_000L
        private val YEAR_SUFFIX_REGEX = Regex("\\s*\\((19\\d{2}|20\\d{2})\\)\\s*$")
    }
}
