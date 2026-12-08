package com.keyif.tv.data.local

import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.keyif.tv.data.remote.NetworkClientProvider
import com.keyif.tv.domain.model.ImageCacheStats
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath

object ImageCacheManager {
    const val IMAGE_CACHE_DIR_NAME = "keyif_image_cache"
    const val IMAGE_DISK_CACHE_MAX_BYTES: Long = 96L * 1024L * 1024L
    const val IMAGE_MEMORY_CACHE_PERCENT: Double = 0.10

    fun cacheDirectory(context: Context): File {
        val dir = File(context.cacheDir, IMAGE_CACHE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun buildImageLoader(context: PlatformContext): ImageLoader {
        val appContext = context.applicationContext
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(appContext, IMAGE_MEMORY_CACHE_PERCENT)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDirectory(appContext).toOkioPath())
                    .maxSizeBytes(IMAGE_DISK_CACHE_MAX_BYTES)
                    .build()
            }
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { NetworkClientProvider.sharedOkHttp }
                    )
                )
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }

    suspend fun getStats(context: Context): ImageCacheStats = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val dir = cacheDirectory(appContext)
        val loader = runCatching { SingletonImageLoader.get(appContext) }.getOrNull()
        val trackedSize = runCatching { loader?.diskCache?.size ?: 0L }.getOrDefault(0L)

        var walkedBytes = 0L
        var fileCount = 0
        dir.walkTopDown().filter { it.isFile }.forEach { file ->
            walkedBytes += file.length()
            if (!file.name.startsWith("journal")) {
                fileCount++
            }
        }

        ImageCacheStats(
            usedBytes = maxOf(trackedSize, walkedBytes),
            maxBytes = IMAGE_DISK_CACHE_MAX_BYTES,
            fileCount = fileCount
        )
    }

    suspend fun clearCache(context: Context): ImageCacheStats = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val loader = runCatching { SingletonImageLoader.get(appContext) }.getOrNull()
        runCatching { loader?.memoryCache?.clear() }
        val diskCache = loader?.diskCache
        if (diskCache != null) {
            runCatching { diskCache.clear() }
        } else {
            cacheDirectory(appContext).listFiles()?.forEach { child ->
                child.deleteRecursively()
            }
        }
        getStats(appContext)
    }
}
