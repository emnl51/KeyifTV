package com.keyif.tv.domain.player

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface ExternalLaunchPreparation {
    data class Ready(
        val adapter: ExternalPlayerAdapter,
        val intent: Intent,
        val request: ExternalPlayerRequest
    ) : ExternalLaunchPreparation

    data class Blocked(
        val title: String,
        val reason: String,
        val requiresInternalOnly: Boolean
    ) : ExternalLaunchPreparation
}

class ExternalPlayerManager(
    private val context: Context
) {
    private val tag = "ExternalPlayerManager"

    fun discoverKnownAndInstalledPlayers(): List<ExternalPlayerDescriptor> {
        val pm = context.packageManager
        val discovered = linkedMapOf<String, ExternalPlayerDescriptor>()

        KnownExternalPlayer.entries.forEach { preset ->
            val resolvedInfo = resolvePreferredActivity(pm, preset.packageName)
            val isInstalled = resolvedInfo != null || isPackageInstalled(pm, preset.packageName)
            val activityClass = resolvedInfo?.activityInfo?.name ?: preset.preferredActivityClass
            discovered[preset.packageName] = ExternalPlayerDescriptor(
                packageName = preset.packageName,
                displayName = preset.displayName,
                activityClassName = activityClass,
                isInstalled = isInstalled,
                isKnownPreset = true,
                capabilities = ExternalPlayerCapabilities(
                    supportsCustomHeaders = preset.supportsCustomHeaders,
                    supportsReferer = preset.supportsReferer,
                    supportsCookies = preset.supportsCookies,
                    supportsSubtitles = preset.supportsSubtitles,
                    supportsResumePosition = preset.supportsResumePosition,
                    supportsReturnResult = preset.supportsReturnResult
                )
            )
        }

        val probeIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/stream.mp4"), "video/*")
        }
        val genericHandlers = queryActivitiesCompat(pm, probeIntent)
        val selfPkg = context.packageName

        genericHandlers.forEach { info ->
            val pkg = info.activityInfo?.packageName?.trim().orEmpty()
            if (pkg.isEmpty() || pkg == selfPkg || discovered.containsKey(pkg)) return@forEach
            val label = runCatching {
                info.loadLabel(pm).toString().trim()
            }.getOrNull().orEmpty().ifBlank { pkg }
            discovered[pkg] = ExternalPlayerDescriptor(
                packageName = pkg,
                displayName = label,
                activityClassName = info.activityInfo?.name,
                isInstalled = true,
                isKnownPreset = false,
                capabilities = ExternalPlayerCapabilities(
                    supportsCustomHeaders = false,
                    supportsReferer = false,
                    supportsCookies = false,
                    supportsSubtitles = false,
                    supportsResumePosition = false,
                    supportsReturnResult = false
                )
            )
        }

        return discovered.values.toList()
    }

    fun getInstalledExternalPlayers(): List<ExternalPlayerDescriptor> =
        discoverKnownAndInstalledPlayers().filter { it.isInstalled }

    fun createAdapter(descriptor: ExternalPlayerDescriptor): ExternalPlayerAdapter {
        return when (KnownExternalPlayer.fromPackageName(descriptor.packageName)) {
            KnownExternalPlayer.JUST_PLAYER -> JustPlayerExternalPlayerAdapter(descriptor)
            KnownExternalPlayer.VLC -> VlcExternalPlayerAdapter(descriptor)
            KnownExternalPlayer.MPV -> MpvExternalPlayerAdapter(descriptor)
            KnownExternalPlayer.KODI -> KodiExternalPlayerAdapter(descriptor)
            null -> GenericExternalPlayerAdapter(descriptor)
        }
    }

    suspend fun prepareLaunch(
        descriptor: ExternalPlayerDescriptor,
        title: String,
        link: ResolvedCloudStreamLink,
        startPositionMs: Long,
        activeSubtitlePayload: ValidatedSubtitlePayload? = null,
        preferredSubtitleLanguage: String? = null
    ): ExternalLaunchPreparation {
        if (!descriptor.isInstalled) {
            return ExternalLaunchPreparation.Blocked(
                title = "${descriptor.displayName} yüklü değil",
                reason = "${descriptor.displayName} cihazda bulunamadı. Lütfen uygulamayı yükleyin veya farklı bir oynatıcı seçin.",
                requiresInternalOnly = false
            )
        }

        val stagedSubtitle = if (descriptor.capabilities.supportsSubtitles) {
            stageSubtitleForExternalPlayer(
                activePayload = activeSubtitlePayload,
                link = link,
                preferredSubtitleLanguage = preferredSubtitleLanguage
            )
        } else {
            null
        }

        val request = ExternalPlayerRequest(
            title = title.ifBlank { "KeyifTV" },
            streamUrl = link.url.trim(),
            mimeType = ExternalPlaybackCompatibility.resolveVideoMimeType(link),
            headers = link.headers,
            referer = link.referer,
            cookies = link.cookies,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
            stagedSubtitle = stagedSubtitle,
            hasDrm = link.drmConfig != null,
            isDirectStream = link.isDirectStream
        )

        val adapter = createAdapter(descriptor)
        return when (val compat = adapter.evaluateCompatibility(request)) {
            ExternalCompatibilityResult.Compatible -> {
                val launchIntent = adapter.buildLaunchIntent(request)
                ExternalLaunchPreparation.Ready(
                    adapter = adapter,
                    intent = launchIntent,
                    request = request
                )
            }
            is ExternalCompatibilityResult.Blocked -> {
                ExternalLaunchPreparation.Blocked(
                    title = "${descriptor.displayName} ile açılamıyor",
                    reason = compat.reason,
                    requiresInternalOnly = compat.requiresInternalOnly
                )
            }
        }
    }

    fun cleanupStagedSubtitles() {
        runCatching {
            val dir = File(context.cacheDir, SUBTITLE_STAGE_DIR)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private suspend fun stageSubtitleForExternalPlayer(
        activePayload: ValidatedSubtitlePayload?,
        link: ResolvedCloudStreamLink,
        preferredSubtitleLanguage: String?
    ): StagedExternalSubtitle? = withContext(Dispatchers.IO) {
        val payloadToUse = activePayload ?: run {
            val normPref = AudioMetadataResolver.normalizeLanguageCode(preferredSubtitleLanguage)
            if (normPref == "off") return@withContext null
            val candidate = if (normPref.isNotBlank()) {
                link.subtitles.firstOrNull {
                    it.isSupported &&
                        AudioMetadataResolver.normalizeLanguageCode(it.language) == normPref
                }
            } else {
                null
            } ?: link.subtitles.firstOrNull {
                it.isSupported &&
                    AudioMetadataResolver.normalizeLanguageCode(it.language) == "tr"
            } ?: link.subtitles.firstOrNull { it.isSupported }
                ?: return@withContext null

            when (val outcome = ExternalSubtitleProcessor.downloadAndValidate(candidate)) {
                is SubtitleLoadOutcome.Success -> outcome.payload
                else -> null
            }
        } ?: return@withContext null

        runCatching {
            val dir = File(context.cacheDir, SUBTITLE_STAGE_DIR).apply { mkdirs() }
            // Prune prior staged files before writing current subtitle
            dir.listFiles()?.forEach { it.delete() }
            val ext = extensionForMimeType(payloadToUse.mimeType)
            val safeBase = payloadToUse.language.ifBlank { "sub" }.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val targetFile = File(dir, "${safeBase}_${System.currentTimeMillis()}.$ext")
            targetFile.writeBytes(payloadToUse.normalizedUtf8Bytes)

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )
            StagedExternalSubtitle(
                contentUri = contentUri,
                fileName = targetFile.name,
                label = payloadToUse.label.ifBlank { payloadToUse.language.uppercase(Locale.ROOT) },
                mimeType = payloadToUse.mimeType
            )
        }.onFailure { err ->
            Log.w(tag, "Failed to stage FileProvider subtitle: ${err.message}")
        }.getOrNull()
    }

    private fun extensionForMimeType(mimeType: String): String = when {
        mimeType.contains("vtt", ignoreCase = true) -> "vtt"
        mimeType.contains("ssa", ignoreCase = true) || mimeType.contains("ass", ignoreCase = true) -> "ass"
        mimeType.contains("ttml", ignoreCase = true) -> "ttml"
        else -> "srt"
    }

    private fun resolvePreferredActivity(pm: PackageManager, packageName: String): ResolveInfo? {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/stream.mp4"), "video/*")
            setPackage(packageName)
        }
        return queryActivitiesCompat(pm, intent).firstOrNull()
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun queryActivitiesCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val SUBTITLE_STAGE_DIR = "external_subtitles"
    }
}
