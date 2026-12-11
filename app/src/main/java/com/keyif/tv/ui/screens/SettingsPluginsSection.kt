@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.cloudstream.CloudStreamInstalledPluginConfig
import com.keyif.tv.cloudstream.CloudStreamManagerUiState
import com.keyif.tv.cloudstream.CloudStreamRepoConfig
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvTextInputBox
import com.keyif.tv.ui.theme.KeyifTvColors
import java.text.DateFormat
import java.util.Date

fun LazyListScope.pluginManagementSettingsItems(
    uiState: CloudStreamManagerUiState,
    repoUrlDraft: String,
    onRepoUrlDraftChange: (String) -> Unit,
    onAddRepository: () -> Unit,
    onRequestConsent: (CloudStreamRepoConfig) -> Unit,
    onRevokeConsent: (String) -> Unit,
    onSyncRepository: (String) -> Unit,
    onToggleRepoEnabled: (String, Boolean) -> Unit,
    onRemoveRepository: (String) -> Unit,
    onRestoreBuiltInRepository: (String) -> Unit = {},
    onQuickAddShortCode: (String) -> Unit = {},
    onEnableOrRequestConsentPlugin: (CloudStreamInstalledPluginConfig) -> Unit,
    onDisablePlugin: (String) -> Unit,
    onUpdatePlugin: (String) -> Unit,
    onUninstallPlugin: (String) -> Unit
) {
    item(key = "cloudstream_repo_add_card") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "CloudStream Depoları & .cs3 Eklentileri",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )
            }

            Text(
                text = "Varsayılan BigBull App deposu ilk açılışta onaylı olarak arka planda eşitlenir ve eklenti listesi hazırlanır; istediğiniz eklentileri listeden tek tıkla kurup etkinleştirebilirsiniz. Aşağıya HTTPS repo.json adresi veya CloudStream kısa kodu (ör. bigbull ya da cutt.ly kodu) girerek yeni depo ekleyebilirsiniz; manuel eklenen depolar açık güvenlik onayı verilmeden indirilmez veya çalıştırılmaz.",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvTextInputBox(
                    value = repoUrlDraft,
                    onValueChange = onRepoUrlDraftChange,
                    placeholder = "https://ornek.com/repo.json veya kısa kod",
                    imeAction = ImeAction.Done,
                    onSubmit = onAddRepository,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("repo_url_input")
                )

                KeyifTvButton(
                    enabled = !uiState.isBusy && repoUrlDraft.isNotBlank(),
                    onClick = onAddRepository,
                    modifier = Modifier.testTag("add_repo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (uiState.isBusy) "İşleniyor..." else "Depo Ekle",
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            if (uiState.shortCodePresets.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Hızlı Kısa Kodlar (veya herhangi bir cutt.ly kısa kodu yazın)",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.TextMuted
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(uiState.shortCodePresets, key = { "short_chip_${it.code}" }) { preset ->
                            val isAlreadyAdded = uiState.repositories.any {
                                it.url.equals(preset.repoUrl, ignoreCase = true)
                            }
                            KeyifTvOutlinedButton(
                                enabled = !uiState.isBusy,
                                onClick = { onQuickAddShortCode(preset.code) },
                                borderColor = if (isAlreadyAdded) {
                                    KeyifTvColors.EmeraldWatched.copy(alpha = 0.6f)
                                } else {
                                    KeyifTvColors.PrimaryAmber.copy(alpha = 0.7f)
                                },
                                focusedBorderColor = if (isAlreadyAdded) {
                                    KeyifTvColors.EmeraldWatched
                                } else {
                                    KeyifTvColors.PrimaryAmber
                                },
                                modifier = Modifier.testTag("short_code_chip_${preset.code}")
                            ) {
                                if (isAlreadyAdded) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = KeyifTvColors.EmeraldWatched,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = if (isAlreadyAdded) {
                                        "#${preset.code} · ${preset.label} (Ekli)"
                                    } else {
                                        "#${preset.code} · ${preset.label}"
                                    },
                                    modifier = Modifier.padding(start = if (isAlreadyAdded) 6.dp else 0.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (!uiState.lastError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                        .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = uiState.lastError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.CrimsonAlert,
                        modifier = Modifier.testTag("plugins_error_banner")
                    )
                }
            } else if (!uiState.statusMessage.isNullOrBlank()) {
                Text(
                    text = uiState.statusMessage!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.testTag("plugins_status_banner")
                )
            }
            if (uiState.restorableBuiltInRepos.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.restorableBuiltInRepos.forEach { spec ->
                        KeyifTvOutlinedButton(
                            enabled = !uiState.isBusy,
                            onClick = { onRestoreBuiltInRepository(spec.url) },
                            borderColor = KeyifTvColors.PrimaryAmber.copy(alpha = 0.7f),
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.testTag("restore_builtin_repo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Varsayılan Depoyu Geri Yükle (${spec.name})",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.repositories.isEmpty()) {
        item(key = "cloudstream_no_repos") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Aktif CloudStream deposu bulunmuyor",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = "Kayıtlı bir depo yok. Yukarıya HTTPS repo.json adresi ekleyebilir veya kaldırılan varsayılan BigBull App deposunu geri yükleyebilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }
        }
    } else {
        item(key = "cloudstream_repos_heading") {
            Text(
                text = "Kayıtlı Depolar (${uiState.repositories.size})",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(uiState.repositories, key = { "repo_${it.url}" }) { repo ->
            RepositoryCardItem(
                repo = repo,
                isBusy = uiState.isBusy,
                onRequestConsent = { onRequestConsent(repo) },
                onRevokeConsent = { onRevokeConsent(repo.url) },
                onSync = { onSyncRepository(repo.url) },
                onToggleEnabled = { onToggleRepoEnabled(repo.url, !repo.enabled) },
                onRemove = { onRemoveRepository(repo.url) }
            )
        }
    }

    if (uiState.plugins.isNotEmpty()) {
        item(key = "cloudstream_plugins_heading") {
            Text(
                text = "Eklentiler (${uiState.plugins.size} · ${uiState.loadedPluginIds.size} Yüklü)",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextSecondary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        items(uiState.plugins, key = { "plugin_${it.repoUrl}_${it.pluginId}" }) { plugin ->
            val repo = uiState.repositories.firstOrNull { it.url.equals(plugin.repoUrl, ignoreCase = true) }
            val isLoaded = plugin.pluginId in uiState.loadedPluginIds
            val updateVersion = uiState.availableUpdatesByPluginId[plugin.pluginId]
            PluginMetadataCardItem(
                plugin = plugin,
                repoConsentGranted = repo?.consentGranted == true,
                isLoaded = isLoaded,
                availableUpdateVersion = updateVersion,
                isBusy = uiState.isBusy,
                onEnable = { onEnableOrRequestConsentPlugin(plugin) },
                onDisable = { onDisablePlugin(plugin.pluginId) },
                onUpdate = { onUpdatePlugin(plugin.pluginId) },
                onUninstall = { onUninstallPlugin(plugin.pluginId) }
            )
        }
    }
}

@Composable
private fun RepositoryCardItem(
    repo: CloudStreamRepoConfig,
    isBusy: Boolean,
    onRequestConsent: () -> Unit,
    onRevokeConsent: () -> Unit,
    onSync: () -> Unit,
    onToggleEnabled: () -> Unit,
    onRemove: () -> Unit
) {
    val consentColor = if (repo.consentGranted) KeyifTvColors.EmeraldWatched else KeyifTvColors.PrimaryAmber
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
            .padding(20.dp)
            .testTag("repo_card_${repo.name}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = repo.name.ifBlank { repo.url },
                        style = MaterialTheme.typography.titleMedium,
                        color = KeyifTvColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (repo.isBuiltIn) {
                        Text(
                            text = "VARSAYILAN",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier
                                .background(
                                    KeyifTvColors.PrimaryAmber.copy(alpha = 0.16f),
                                    RoundedCornerShape(6.dp)
                                )
                                .border(
                                    1.dp,
                                    KeyifTvColors.PrimaryAmber.copy(alpha = 0.45f),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("repo_builtin_badge_${repo.name}")
                        )
                    }
                    if (!repo.shortCode.isNullOrBlank()) {
                        Text(
                            text = "#${repo.shortCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier
                                .background(
                                    KeyifTvColors.SurfaceFocused,
                                    RoundedCornerShape(6.dp)
                                )
                                .border(
                                    1.dp,
                                    KeyifTvColors.HairlineBorder,
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("repo_shortcode_badge_${repo.shortCode}")
                        )
                    }
                }
                Text(
                    text = repo.url,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (repo.consentGranted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = consentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (repo.consentGranted) "Güvenlik Onayı Verildi" else "Onay Bekleniyor",
                    style = MaterialTheme.typography.labelMedium,
                    color = consentColor
                )
            }
        }

        if (repo.description.isNotBlank()) {
            Text(
                text = repo.description,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        val syncSummary = buildList {
            add("Manifest v${repo.manifestVersion}")
            add("${repo.pluginListUrls.size} liste")
            if (repo.lastSyncedAtMs > 0L) {
                add("Son eşitleme: ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(repo.lastSyncedAtMs))}")
            }
            if (!repo.enabled) add("Pasif")
        }.joinToString(" · ")

        Text(
            text = syncSummary,
            style = MaterialTheme.typography.labelMedium,
            color = KeyifTvColors.TextSecondary
        )

        if (!repo.lastError.isNullOrBlank()) {
            Text(
                text = "Uyarı: ${repo.lastError}",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.CrimsonAlert
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!repo.consentGranted) {
                KeyifTvButton(
                    enabled = !isBusy,
                    onClick = onRequestConsent,
                    modifier = Modifier.testTag("repo_grant_consent_${repo.name}")
                ) {
                    Text("Güvenlik Onayı Ver")
                }
            } else {
                KeyifTvOutlinedButton(
                    enabled = !isBusy,
                    onClick = onRevokeConsent,
                    borderColor = KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.testTag("repo_revoke_consent_${repo.name}")
                ) {
                    Text("Onayı Kaldır")
                }
            }

            KeyifTvOutlinedButton(
                enabled = !isBusy,
                onClick = onSync,
                modifier = Modifier.testTag("repo_sync_${repo.name}")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Eşitle", modifier = Modifier.padding(start = 6.dp))
            }

            KeyifTvOutlinedButton(
                enabled = !isBusy,
                onClick = onToggleEnabled,
                modifier = Modifier.testTag("repo_toggle_${repo.name}")
            ) {
                Text(if (repo.enabled) "Devre Dışı Bırak" else "Etkinleştir")
            }

            KeyifTvOutlinedButton(
                enabled = !isBusy,
                onClick = onRemove,
                borderColor = KeyifTvColors.CrimsonAlert.copy(alpha = 0.6f),
                focusedBorderColor = KeyifTvColors.CrimsonAlert,
                modifier = Modifier.testTag("repo_remove_${repo.name}")
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("Sil", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun PluginMetadataCardItem(
    plugin: CloudStreamInstalledPluginConfig,
    repoConsentGranted: Boolean,
    isLoaded: Boolean,
    availableUpdateVersion: Int?,
    isBusy: Boolean,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit
) {
    val hasLocalFile = !plugin.localFilePath.isNullOrBlank()
    val statusText = when {
        !repoConsentGranted -> "Depo Onayı Gerekli"
        isLoaded -> "Etkin · Yüklü"
        plugin.enabled -> "Etkin (Yükleme Bekliyor)"
        hasLocalFile -> "İndirildi · Pasif"
        else -> "Uzak Eklenti (İndirilmedi)"
    }
    val statusColor = when {
        isLoaded -> KeyifTvColors.EmeraldWatched
        !plugin.lastError.isNullOrBlank() -> KeyifTvColors.CrimsonAlert
        !repoConsentGranted -> KeyifTvColors.PrimaryAmber
        else -> KeyifTvColors.TextSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
            .padding(18.dp)
            .testTag("plugin_card_${plugin.pluginId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = plugin.name,
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor
            )
        }

        val metaLine = buildList {
            add("v${plugin.version}")
            add("API v${plugin.apiVersion}")
            plugin.language?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
            if (plugin.authors.isNotEmpty()) add(plugin.authors.joinToString(", "))
            if (plugin.tvTypes.isNotEmpty()) add(plugin.tvTypes.joinToString("/"))
        }.joinToString(" · ")

        Text(
            text = metaLine,
            style = MaterialTheme.typography.labelMedium,
            color = KeyifTvColors.TextSecondary
        )

        if (!plugin.description.isNullOrBlank()) {
            Text(
                text = plugin.description!!,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!plugin.lastError.isNullOrBlank()) {
            Text(
                text = plugin.lastError!!,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.CrimsonAlert
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (plugin.enabled && isLoaded) {
                KeyifTvOutlinedButton(
                    enabled = !isBusy,
                    onClick = onDisable,
                    modifier = Modifier.testTag("plugin_disable_${plugin.pluginId}")
                ) {
                    Text("Devre Dışı Bırak")
                }
            } else {
                KeyifTvButton(
                    enabled = !isBusy,
                    onClick = onEnable,
                    modifier = Modifier.testTag("plugin_enable_${plugin.pluginId}")
                ) {
                    Text(if (repoConsentGranted) "Etkinleştir" else "Onayla ve Etkinleştir")
                }
            }

            if (availableUpdateVersion != null) {
                KeyifTvOutlinedButton(
                    enabled = !isBusy && repoConsentGranted,
                    onClick = onUpdate,
                    borderColor = KeyifTvColors.PrimaryAmber,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.testTag("plugin_update_${plugin.pluginId}")
                ) {
                    Text("Güncelle (v$availableUpdateVersion)")
                }
            }

            if (hasLocalFile) {
                KeyifTvOutlinedButton(
                    enabled = !isBusy,
                    onClick = onUninstall,
                    borderColor = KeyifTvColors.CrimsonAlert.copy(alpha = 0.6f),
                    focusedBorderColor = KeyifTvColors.CrimsonAlert,
                    modifier = Modifier.testTag("plugin_uninstall_${plugin.pluginId}")
                ) {
                    Text("Kaldır")
                }
            }
        }
    }
}

@Composable
fun RepositorySecurityConsentDialog(
    repo: CloudStreamRepoConfig,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val cancelFocusRequester = remember { FocusRequester() }
    LaunchedEffect(repo.url) {
        runCatching { cancelFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
            .background(Color.Black.copy(alpha = 0.80f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 660.dp)
                .background(KeyifTvColors.Surface, RoundedCornerShape(18.dp))
                .border(2.dp, KeyifTvColors.PrimaryAmber, RoundedCornerShape(18.dp))
                .padding(28.dp)
                .focusGroup()
                .focusRestorer()
                .testTag("repo_security_consent_dialog"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = "Üçüncü Parti Depo Güvenlik Onayı",
                    style = MaterialTheme.typography.headlineMedium,
                    color = KeyifTvColors.TextPrimary
                )
            }

            val consentTargetSummary = buildString {
                append("Depo: ${repo.name.ifBlank { repo.url }}")
                if (!repo.shortCode.isNullOrBlank()) {
                    append("\nKısa Kod: ${repo.shortCode}")
                }
                append("\nÇözümlenen Adres: ${repo.url}")
            }
            Text(
                text = consentTargetSummary,
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.testTag("consent_repo_resolved_summary")
            )

            Text(
                text = "Bu depodan indirilecek .cs3 eklentileri Android'de PathClassLoader aracılığıyla KeyifTV ile aynı uygulama sürecinde çalıştırılır. Eklentiler için işletim sistemi düzeyinde ayrı bir sandbox izolasyonu yoktur.",
                style = MaterialTheme.typography.bodyLarge,
                color = KeyifTvColors.TextPrimary
            )

            Text(
                text = "SHA-256 doğrulaması yalnızca dosya bütünlüğünü kontrol eder; kodun güvenilir veya zararsız olduğunu garanti etmez. Yalnızca kaynağına güvendiğiniz depoları onaylayın.",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KeyifTvOutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(cancelFocusRequester)
                        .testTag("consent_decline_button")
                ) {
                    Text("Vazgeç")
                }

                KeyifTvButton(
                    onClick = onAccept,
                    containerColor = KeyifTvColors.PrimaryAmber,
                    contentColor = Color(0xFF0B0E14),
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14),
                    modifier = Modifier.testTag("consent_accept_button")
                ) {
                    Text("Riskleri Anladım, Onayla")
                }
            }
        }
    }
}
