@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.keyif.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors

@Composable
fun TvPlayerAutoScanOverlay(
    mediaTitle: String,
    episodeLabel: String,
    scanningState: AutoSourceScanPhase.Scanning,
    onCancelAndBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { cancelFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
            .testTag("player_autoscan_loading_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 620.dp)
                .background(KeyifTvColors.Surface, RoundedCornerShape(18.dp))
                .border(1.5.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (mediaTitle.isNotBlank()) {
                val titleHeader = if (episodeLabel.isNotBlank()) "$mediaTitle · $episodeLabel" else mediaTitle
                Text(
                    text = titleHeader,
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }

            Text(
                text = "Kaynaklar aranıyor...",
                style = MaterialTheme.typography.headlineMedium,
                color = KeyifTvColors.TextPrimary,
                modifier = Modifier.testTag("player_autoscan_title")
            )

            if (scanningState.totalProviders > 0) {
                Text(
                    text = "${scanningState.totalProviders} sağlayıcı taranıyor",
                    style = MaterialTheme.typography.bodyLarge,
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.testTag("player_autoscan_provider_count")
                )
            }

            if (scanningState.matchedCount > 0) {
                Text(
                    text = "${scanningState.matchedCount} uygun eşleşme bulundu",
                    style = MaterialTheme.typography.bodyLarge,
                    color = KeyifTvColors.EmeraldWatched,
                    modifier = Modifier.testTag("player_autoscan_matched_count")
                )
            }

            if (scanningState.resolvingLinks) {
                val providerSuffix = scanningState.activeProviderName?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                Text(
                    text = "Kaynak bağlantıları kontrol ediliyor...$providerSuffix",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary,
                    modifier = Modifier.testTag("player_autoscan_resolving_text")
                )
            }

            if (scanningState.statusHint.isNotBlank()) {
                Text(
                    text = scanningState.statusHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextMuted
                )
            }

            Box(modifier = Modifier.padding(top = 6.dp)) {
                KeyifTvOutlinedButton(
                    onClick = onCancelAndBack,
                    borderColor = KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .testTag("player_autoscan_cancel_button")
                ) {
                    Text("İptal ve Geri Dön")
                }
            }
        }
    }
}

@Composable
fun TvPlayerAutoScanFailedOverlay(
    mediaTitle: String,
    episodeLabel: String,
    failedState: AutoSourceScanPhase.Failed,
    onRetry: () -> Unit,
    onOpenManualSources: (() -> Unit)?,
    onOpenPlaybackSettings: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(failedState) {
        runCatching { retryFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
            .testTag("player_autoscan_failed_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 460.dp, max = 680.dp)
                .background(KeyifTvColors.Surface, RoundedCornerShape(18.dp))
                .border(1.5.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
                .padding(28.dp)
                .focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (mediaTitle.isNotBlank()) {
                val titleHeader = if (episodeLabel.isNotBlank()) "$mediaTitle · $episodeLabel" else mediaTitle
                Text(
                    text = titleHeader,
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }

            Text(
                text = failedState.title,
                style = MaterialTheme.typography.headlineMedium,
                color = KeyifTvColors.TextPrimary,
                modifier = Modifier.testTag("player_autoscan_failed_title")
            )

            Text(
                text = failedState.message,
                style = MaterialTheme.typography.bodyLarge,
                color = KeyifTvColors.TextSecondary,
                modifier = Modifier.testTag("player_autoscan_failed_message")
            )

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KeyifTvButton(
                    onClick = onRetry,
                    containerColor = KeyifTvColors.PrimaryAmber,
                    contentColor = Color(0xFF0B0E14),
                    modifier = Modifier
                        .focusRequester(retryFocus)
                        .testTag("player_autoscan_retry_button")
                ) {
                    Text("Yeniden Dene")
                }

                if (onOpenManualSources != null) {
                    KeyifTvOutlinedButton(
                        onClick = onOpenManualSources,
                        borderColor = KeyifTvColors.PrimaryAmber,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.testTag("player_autoscan_manual_sources_button")
                    ) {
                        Text("Manuel Kaynak Seçimi")
                    }
                }

                if (onOpenPlaybackSettings != null) {
                    val qualitySuffix = failedState.qualityRangeLabel.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    KeyifTvOutlinedButton(
                        onClick = onOpenPlaybackSettings,
                        borderColor = KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.testTag("player_autoscan_quality_settings_button")
                    ) {
                        Text("Kalite Ayarlarını Aç$qualitySuffix")
                    }
                }

                KeyifTvOutlinedButton(
                    onClick = onBack,
                    borderColor = KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.testTag("player_autoscan_back_button")
                ) {
                    Text("Geri")
                }
            }
        }
    }
}
