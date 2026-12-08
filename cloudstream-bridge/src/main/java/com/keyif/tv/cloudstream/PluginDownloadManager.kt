package com.keyif.tv.cloudstream

import android.content.Context
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class DownloadedPluginArtifact(
    val archiveFile: File,
    val sha256: String,
    val byteSize: Long,
    val manifest: CloudStreamPluginManifest
)

/**
 * Downloads `.cs3` archives over HTTPS, verifies bounded size + optional SHA-256 + ZIP/DEX/manifest
 * integrity using a staging file, and sets the final file read-only before `PathClassLoader` loading.
 */
class PluginDownloadManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient = CloudStreamRuntimeHost.okHttpClient,
    private val pluginLoader: CloudStreamPluginLoader,
    private val rootStorageDir: File = File(context.filesDir, "cloudstream_plugins")
) {
    suspend fun downloadAndVerify(
        repoUrl: String,
        pluginId: String,
        downloadUrl: String,
        expectedSha256: String?
    ): Result<DownloadedPluginArtifact> = withContext(Dispatchers.IO) {
        runCatching {
            require(CloudStreamRuntimeHost.isSafeHttpsUrl(downloadUrl)) {
                "Eklenti indirme adresi güvenli HTTPS değil"
            }

            val targetFile = targetArchiveFile(repoUrl = repoUrl, pluginId = pluginId)
            targetFile.parentFile?.mkdirs()

            val stagingFile = File(targetFile.parentFile, "${targetFile.name}.tmp.${System.currentTimeMillis()}")
            try {
                val request = Request.Builder()
                    .url(downloadUrl.trim())
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Eklenti indirilemedi (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IOException("İndirme yanıtı boş")
                    val contentLength = body.contentLength()
                    if (contentLength > MAX_ARCHIVE_BYTES) {
                        throw IOException(".cs3 eklenti dosyası 25 MB sınırını aşıyor")
                    }

                    body.byteStream().buffered().use { input ->
                        stagingFile.outputStream().buffered().use { output ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_ARCHIVE_BYTES) {
                                    throw IOException(".cs3 eklenti dosyası 25 MB sınırını aşıyor")
                                }
                                output.write(buf, 0, read)
                            }
                        }
                    }
                }

                val validated = pluginLoader.validateArchive(
                    archiveFile = stagingFile,
                    expectedSha256 = expectedSha256
                ).getOrThrow()

                // Atomically replace existing artifact while keeping target read-only afterward
                if (targetFile.exists()) {
                    targetFile.setWritable(true)
                    if (!targetFile.delete()) {
                        throw IOException("Mevcut eklenti dosyası güncellenemedi: ${targetFile.name}")
                    }
                }
                if (!stagingFile.renameTo(targetFile)) {
                    stagingFile.copyTo(targetFile, overwrite = true)
                    stagingFile.delete()
                }
                targetFile.setReadOnly()

                DownloadedPluginArtifact(
                    archiveFile = targetFile,
                    sha256 = validated.sha256,
                    byteSize = targetFile.length(),
                    manifest = validated.manifest
                )
            } finally {
                if (stagingFile.exists()) {
                    stagingFile.setWritable(true)
                    stagingFile.delete()
                }
            }
        }
    }

    fun deletePluginFile(localFilePath: String?): Boolean {
        val clean = localFilePath?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val file = File(clean)
        if (!file.exists()) return false
        file.setWritable(true)
        return file.delete()
    }

    fun deleteRepositoryFiles(repoUrl: String): Boolean {
        val dir = repoDirectory(repoUrl)
        if (!dir.exists()) return false
        dir.walkBottomUp().forEach { f ->
            f.setWritable(true)
            f.delete()
        }
        return true
    }

    fun targetArchiveFile(repoUrl: String, pluginId: String): File {
        val repoDir = repoDirectory(repoUrl)
        val safePluginName = sanitizeFilename(pluginId)
        return File(repoDir, "$safePluginName.cs3")
    }

    private fun repoDirectory(repoUrl: String): File =
        File(rootStorageDir, shortSha256(repoUrl.trim().lowercase()))

    private fun sanitizeFilename(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64)
        return cleaned.ifBlank { shortSha256(raw) }
    }

    companion object {
        const val MAX_ARCHIVE_BYTES = 25L * 1024L * 1024L

        private fun shortSha256(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
            return digest.take(10).joinToString("") { "%02x".format(it) }
        }
    }
}
