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
    private val maxConcurrentProviders = concurrencyLimit.coerceIn(1, MAX_CONCURRENCY)

    fun searchProgressively(
        searchId: String,
        context: TmdbSearchContext
    ): Flow<ProviderSearchEvent> = channelFlow {
        val compatibleProviders = providersSupplier()
            .filter { ProviderResultMatcher.isProviderCompatible(it, context.mediaTypeRaw) }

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

        val queries = listOf(context.title.trim(), context.originalTitle.trim())
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

        if (queries.isEmpty()) {
            emitEvent(ProviderSearchEvent.Empty(searchId, providerId, provider.name, 0L))
            emitEvent(ProviderSearchEvent.Completed(searchId, providerId, provider.name, 0))
            return
        }

        try {
            val rawResponses = withTimeout(providerTimeoutMs) {
                val combined = mutableListOf<SearchResponse>()
                for (q in queries) {
                    val found = provider.search(q).orEmpty()
                    combined.addAll(found)
                    val matchedNow = ProviderResultMatcher.matchAndRank(provider, context, combined)
                    if (matchedNow.results.isNotEmpty()) {
                        break
                    }
                }
                combined
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val matchedBatch = ProviderResultMatcher.matchAndRank(
                provider = provider,
                context = context,
                rawResponses = rawResponses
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
            emitEvent(
                ProviderSearchEvent.Error(
                    searchId = searchId,
                    providerId = providerId,
                    providerName = provider.name,
                    errorMessage = t.message?.take(120) ?: t.javaClass.simpleName,
                    latencyMs = elapsedMs
                )
            )
            emitEvent(ProviderSearchEvent.Completed(searchId, providerId, provider.name, 0))
        }
    }

    companion object {
        const val DEFAULT_CONCURRENCY = 3
        const val MAX_CONCURRENCY = 4
        const val DEFAULT_PROVIDER_TIMEOUT_MS = 8_000L
    }
}
