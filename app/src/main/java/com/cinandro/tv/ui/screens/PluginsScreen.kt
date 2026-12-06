@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.InstalledPluginInfo
import com.cinandro.tv.domain.model.PluginInstallState
import com.cinandro.tv.domain.model.RepoConnectionTestResult
import com.cinandro.tv.domain.model.SourceRepository
import com.cinandro.tv.plugin.api.PluginCatalogEntry
import com.cinandro.tv.plugin.api.PluginStatus
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.components.TvTextInputBox
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch

private enum class PluginsTab(
    val labelTr: String,
    val testTag: String
) {
    INSTALLED("Kurulu Eklentiler", "plugins_tab_installed"),
    CATALOG("Eklenti Kataloğu", "plugins_tab_catalog"),
    REPOSITORIES("Repolar & Bağlantı", "plugins_tab_repos")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PluginsScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository
) {
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(PluginsTab.INSTALLED) }

    var repoInputDraft by remember { mutableStateOf("") }
    var isTestingRepo by remember { mutableStateOf(false) }
    var isAddingRepo by remember { mutableStateOf(false) }
    var isRefreshingAll by remember { mutableStateOf(false) }
    var refreshingRepoId by remember { mutableStateOf<String?>(null) }
    var lastTestResult by remember { mutableStateOf<RepoConnectionTestResult?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var selectedRepoFilterId by remember { mutableStateOf<String?>(null) }
    var catalogQuery by remember { mutableStateOf("") }

    val installState by repository.pluginInstallState.collectAsState()
    val installedById = remember(snapshot.installedPlugins) {
        snapshot.installedPlugins.associateBy { it.pluginId }
    }
    val enabledCount = remember(snapshot.installedPlugins, snapshot.pluginSettings.safeModeEnabled) {
        snapshot.installedPlugins.count {
            it.isEnabled && (it.isBundled || !snapshot.pluginSettings.safeModeEnabled)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background)
    ) {
        // Header + Top Tab Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = TvOverscan.Horizontal,
                    end = TvOverscan.Horizontal,
                    top = TvOverscan.Vertical,
                    bottom = 14.dp
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Extension,
                        contentDescription = null,
                        tint = CinandroColors.PrimaryAmber,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Eklenti ve Repository Merkezi",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CinandroColors.TextPrimary
                        )
                        Text(
                            text = "${snapshot.installedPlugins.size} Kurulu ($enabledCount Etkin) · ${snapshot.catalogPlugins.size} Katalog · ${snapshot.repositories.size} Repo",
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                }

                CinandroFilterChip(
                    selected = snapshot.pluginSettings.safeModeEnabled,
                    onClick = {
                        scope.launch {
                            repository.setPluginSafeModeEnabled(!snapshot.pluginSettings.safeModeEnabled)
                            statusBanner = if (!snapshot.pluginSettings.safeModeEnabled) {
                                "Güvenli Mod etkinleştirildi: Yalnızca yerleşik modüller çalışır."
                            } else {
                                "Güvenli Mod kapatıldı: Etkin JSON eklentileri yeniden yüklendi."
                            }
                        }
                    },
                    modifier = Modifier.testTag("plugins_safe_mode_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (snapshot.pluginSettings.safeModeEnabled) "Güvenli Mod: AÇIK" else "Güvenli Mod: Kapalı",
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            PluginsTopTabBar(
                selectedTab = selectedTab,
                installedCount = snapshot.installedPlugins.size,
                catalogCount = snapshot.catalogPlugins.size,
                repoCount = snapshot.repositories.size,
                onSelectTab = { selectedTab = it }
            )

            // Live Install / Status Banner
            when (val st = installState) {
                is PluginInstallState.Downloading -> {
                    PluginStatusStrip(
                        text = "Eklenti paketi indiriliyor... %${st.progressPercent}",
                        accentColor = CinandroColors.PrimaryAmber
                    )
                }
                is PluginInstallState.Verifying -> {
                    PluginStatusStrip(
                        text = "SHA-256 bütünlüğü ve manifest sürümü doğrulanıyor...",
                        accentColor = CinandroColors.PrimaryAmber
                    )
                }
                is PluginInstallState.Installed -> {
                    PluginStatusStrip(
                        text = "Eklenti doğrulandı ve başarıyla kuruldu.",
                        accentColor = CinandroColors.EmeraldWatched
                    )
                }
                is PluginInstallState.Failed -> {
                    PluginStatusStrip(
                        text = "Kurulum hatası: ${st.message}",
                        accentColor = CinandroColors.CrimsonAlert
                    )
                }
                PluginInstallState.Idle -> {
                    statusBanner?.takeIf { it.isNotBlank() }?.let { msg ->
                        PluginStatusStrip(
                            text = msg,
                            accentColor = CinandroColors.PrimaryAmber
                        )
                    }
                }
            }
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
            },
            modifier = Modifier.weight(1f),
            label = "pluginsTabContent"
        ) { activeTab ->
            when (activeTab) {
                PluginsTab.INSTALLED -> {
                    InstalledPluginsTabContent(
                        snapshot = snapshot,
                        onToggleEnabled = { pluginId, enabled ->
                            scope.launch {
                                repository.setPluginEnabled(pluginId, enabled)
                                statusBanner = if (enabled) "Eklenti etkinleştirildi." else "Eklenti devre dışı bırakıldı."
                            }
                        },
                        onUninstall = { plugin ->
                            scope.launch {
                                repository.uninstallPlugin(plugin.pluginId).fold(
                                    onSuccess = {
                                        statusBanner = "\"${plugin.name}\" kaldırıldı ve dosyaları temizlendi."
                                    },
                                    onFailure = { err ->
                                        statusBanner = err.message ?: "Eklenti kaldırılamadı."
                                    }
                                )
                            }
                        },
                        onToggleHttpsOnly = { httpsOnly ->
                            scope.launch {
                                repository.updatePluginSettings { it.copy(httpsOnly = httpsOnly) }
                            }
                        },
                        onBrowseCatalog = { selectedTab = PluginsTab.CATALOG }
                    )
                }

                PluginsTab.CATALOG -> {
                    PluginCatalogTabContent(
                        repositories = snapshot.repositories,
                        catalogPlugins = snapshot.catalogPlugins,
                        installedById = installedById,
                        installState = installState,
                        selectedRepoFilterId = selectedRepoFilterId,
                        onSelectRepoFilterId = { selectedRepoFilterId = it },
                        catalogQuery = catalogQuery,
                        onCatalogQueryChange = { catalogQuery = it },
                        onInstallOrUpdate = { entry ->
                            scope.launch {
                                repository.clearPluginInstallState()
                                repository.installOrUpdatePlugin(entry).fold(
                                    onSuccess = { installed ->
                                        statusBanner = "\"${installed.name}\" (v${installed.version}) kuruldu ve etkinleştirildi."
                                    },
                                    onFailure = { err ->
                                        statusBanner = err.message ?: "Kurulum başarısız."
                                    }
                                )
                            }
                        },
                        onUninstall = { pluginId, pluginName ->
                            scope.launch {
                                repository.uninstallPlugin(pluginId).onSuccess {
                                    statusBanner = "\"$pluginName\" kaldırıldı."
                                }
                            }
                        },
                        onOpenRepos = { selectedTab = PluginsTab.REPOSITORIES }
                    )
                }

                PluginsTab.REPOSITORIES -> {
                    RepositoriesTabContent(
                        repositories = snapshot.repositories,
                        repoInputDraft = repoInputDraft,
                        onRepoInputChange = { repoInputDraft = it },
                        isTesting = isTestingRepo,
                        isAdding = isAddingRepo,
                        isRefreshingAll = isRefreshingAll,
                        refreshingRepoId = refreshingRepoId,
                        lastTestResult = lastTestResult,
                        onTestConnection = {
                            if (!isTestingRepo && repoInputDraft.isNotBlank()) {
                                scope.launch {
                                    isTestingRepo = true
                                    lastTestResult = repository.testCloudStreamRepository(repoInputDraft)
                                    isTestingRepo = false
                                }
                            }
                        },
                        onAddRepository = {
                            if (!isAddingRepo && repoInputDraft.isNotBlank()) {
                                scope.launch {
                                    isAddingRepo = true
                                    repository.addCloudStreamRepository(repoInputDraft).fold(
                                        onSuccess = { added ->
                                            repoInputDraft = ""
                                            lastTestResult = null
                                            statusBanner = "\"${added.name}\" eklendi (${added.pluginCount} eklenti kataloga alındı)."
                                        },
                                        onFailure = { err ->
                                            statusBanner = err.message ?: "Repository eklenemedi."
                                        }
                                    )
                                    isAddingRepo = false
                                }
                            }
                        },
                        onRefreshAll = {
                            scope.launch {
                                isRefreshingAll = true
                                repository.refreshAllCloudStreamRepositories().fold(
                                    onSuccess = { count ->
                                        statusBanner = "Tüm repolar yenilendi ($count eklenti güncellendi)."
                                    },
                                    onFailure = { err ->
                                        statusBanner = err.message ?: "Yenileme hatası."
                                    }
                                )
                                isRefreshingAll = false
                            }
                        },
                        onRefreshRepo = { repo ->
                            scope.launch {
                                refreshingRepoId = repo.repoId
                                repository.refreshCloudStreamRepository(repo.repoId).fold(
                                    onSuccess = { cnt ->
                                        statusBanner = "\"${repo.name}\" yenilendi ($cnt eklenti)."
                                    },
                                    onFailure = { err ->
                                        statusBanner = "\"${repo.name}\" yenileme hatası: ${err.message}"
                                    }
                                )
                                refreshingRepoId = null
                            }
                        },
                        onOpenCatalogForRepo = { repoId ->
                            selectedRepoFilterId = repoId
                            selectedTab = PluginsTab.CATALOG
                        },
                        onRemoveRepo = { repo ->
                            scope.launch {
                                if (selectedRepoFilterId == repo.repoId) {
                                    selectedRepoFilterId = null
                                }
                                repository.removeCloudStreamRepository(repo.repoId)
                                statusBanner = "\"${repo.name}\" kaldırıldı."
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginsTopTabBar(
    selectedTab: PluginsTab,
    installedCount: Int,
    catalogCount: Int,
    repoCount: Int,
    onSelectTab: (PluginsTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(CinandroColors.Surface, RoundedCornerShape(12.dp))
            .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
            .padding(6.dp)
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(PluginsTab.entries, key = { it.name }) { tab ->
                val countSuffix = when (tab) {
                    PluginsTab.INSTALLED -> " ($installedCount)"
                    PluginsTab.CATALOG -> " ($catalogCount)"
                    PluginsTab.REPOSITORIES -> " ($repoCount)"
                }
                PluginTabChip(
                    label = "${tab.labelTr}$countSuffix",
                    selected = selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.testTag(tab.testTag)
                )
            }
        }
    }
}

@Composable
private fun PluginTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp)

    val containerColor = when {
        selected -> CinandroColors.PrimaryAmber
        isFocused || isHovered -> CinandroColors.SurfaceFocused
        else -> Color.Transparent
    }
    val contentColor = when {
        selected -> Color(0xFF0B0E14)
        isFocused || isHovered -> CinandroColors.TextPrimary
        else -> CinandroColors.TextSecondary
    }
    val borderColor = when {
        isFocused && selected -> Color.White
        isFocused -> CinandroColors.PrimaryAmber
        isHovered -> CinandroColors.PrimaryAmber.copy(alpha = 0.65f)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(containerColor, shape)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(1.5.dp, borderColor, shape)
                } else {
                    Modifier
                }
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun PluginStatusStrip(
    text: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CinandroColors.Surface, RoundedCornerShape(10.dp))
            .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Security,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledPluginsTabContent(
    snapshot: CinandroEngineSnapshot,
    onToggleEnabled: (String, Boolean) -> Unit,
    onUninstall: (InstalledPluginInfo) -> Unit,
    onToggleHttpsOnly: (Boolean) -> Unit,
    onBrowseCatalog: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvOverscan.Horizontal,
            end = TvOverscan.Horizontal,
            top = 4.dp,
            bottom = TvOverscan.Vertical
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (snapshot.installedPlugins.isEmpty()) {
            item(key = "installed_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Henüz kurulu eklenti bulunmuyor",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Eklenti Kataloğu sekmesinden tek tek eklenti kurabilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                    CinandroButton(onClick = onBrowseCatalog) {
                        Text("Kataloğu Aç")
                    }
                }
            }
        } else {
            items(snapshot.installedPlugins, key = { it.pluginId }) { plugin ->
                val pausedBySafeMode = !plugin.isBundled && snapshot.pluginSettings.safeModeEnabled
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Surface, RoundedCornerShape(14.dp))
                        .border(
                            1.dp,
                            if (plugin.autoDisabledBySafeMode) CinandroColors.CrimsonAlert.copy(alpha = 0.7f)
                            else CinandroColors.HairlineBorder,
                            RoundedCornerShape(14.dp)
                        )
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = plugin.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = CinandroColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "v${plugin.version} · API v${plugin.apiVersion}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CinandroColors.PrimaryAmber
                                )
                                if (plugin.isBundled) {
                                    Text(
                                        text = "Yerleşik",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CinandroColors.EmeraldWatched
                                    )
                                }
                            }
                            if (plugin.description.isNotBlank()) {
                                Text(
                                    text = plugin.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CinandroColors.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val meta = buildList {
                                add("Dil: ${plugin.language}")
                                add("Geliştirici: ${plugin.authorsLabel}")
                                add("Kaynak: ${plugin.repoName}")
                                if (plugin.fileSize > 0L) add("${(plugin.fileSize / 1024L).coerceAtLeast(1L)} KB")
                                plugin.fileHash?.takeIf { it.isNotBlank() }?.let {
                                    add("SHA-256: ${it.take(10)}…")
                                }
                            }.joinToString(" · ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CinandroFilterChip(
                                selected = plugin.isEnabled && !pausedBySafeMode,
                                containerColor = CinandroColors.Background,
                                onClick = { onToggleEnabled(plugin.pluginId, !plugin.isEnabled) },
                                modifier = Modifier.testTag("toggle_installed_${plugin.pluginId}")
                            ) {
                                Text(
                                    when {
                                        pausedBySafeMode -> "Güvenli Modda Duraklatıldı"
                                        plugin.isEnabled -> "Etkin"
                                        else -> "Devre Dışı"
                                    }
                                )
                            }

                            if (!plugin.isBundled) {
                                CinandroOutlinedButton(
                                    onClick = { onUninstall(plugin) },
                                    borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.65f),
                                    focusedBorderColor = CinandroColors.CrimsonAlert,
                                    modifier = Modifier.testTag("uninstall_plugin_${plugin.pluginId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Kaldır",
                                        tint = CinandroColors.CrimsonAlert,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text("Kaldır", modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }

                    if (plugin.autoDisabledBySafeMode || !plugin.lastError.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = CinandroColors.CrimsonAlert,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = plugin.lastError ?: "Güvenli Mod bu eklentiyi ardışık hatalar nedeniyle durdurdu.",
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.CrimsonAlert
                            )
                        }
                    }
                }
            }
        }

        // Security & Google Play Integrity card
        item(key = "plugin_security_policy_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(16.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = CinandroColors.PrimaryAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Güvenlik ve Bütünlük Koruması",
                            style = MaterialTheme.typography.titleLarge,
                            color = CinandroColors.TextPrimary
                        )
                    }

                    CinandroFilterChip(
                        selected = snapshot.pluginSettings.httpsOnly,
                        containerColor = CinandroColors.Background,
                        onClick = { onToggleHttpsOnly(!snapshot.pluginSettings.httpsOnly) },
                        modifier = Modifier.testTag("toggle_https_only")
                    ) {
                        Text(
                            if (snapshot.pluginSettings.httpsOnly) "HTTPS Zorunlu: Açık" else "HTTPS Zorunlu: Kapalı"
                        )
                    }
                }

                Text(
                    text = "• Uzak depolardan indirilen tüm paketlerde HTTPS, SHA-256 özeti, maksimum ${snapshot.pluginSettings.maxPackageBytes / 1024} KB boyut sınırı, ${snapshot.pluginSettings.requestTimeoutMs / 1000} sn zaman aşımı ve API v1 uyumluluk doğrulaması uygulanır.\n• Google Play Sistem Bütünlüğü politikası ve Android süreç içi bellek sınırları gereği uzaktan .dex/.jar/.so ikili kodu yüklenmez; yalnızca uygulama içi modüller ve doğrulanmış JSON kaynak paketleri çalıştırılır.\n• Ardışık ${snapshot.pluginSettings.autoDisableThreshold} hata veren eklentiler Güvenli Mod tarafından otomatik devre dışı bırakılır.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginCatalogTabContent(
    repositories: List<SourceRepository>,
    catalogPlugins: List<PluginCatalogEntry>,
    installedById: Map<String, InstalledPluginInfo>,
    installState: PluginInstallState,
    selectedRepoFilterId: String?,
    onSelectRepoFilterId: (String?) -> Unit,
    catalogQuery: String,
    onCatalogQueryChange: (String) -> Unit,
    onInstallOrUpdate: (PluginCatalogEntry) -> Unit,
    onUninstall: (String, String) -> Unit,
    onOpenRepos: () -> Unit
) {
    val filteredCatalog = remember(catalogPlugins, selectedRepoFilterId, catalogQuery) {
        val q = catalogQuery.trim().lowercase()
        catalogPlugins.filter { entry ->
            val matchesRepo = selectedRepoFilterId == null || entry.repoId == selectedRepoFilterId
            val matchesQuery = q.isEmpty() ||
                entry.name.lowercase().contains(q) ||
                entry.description.lowercase().contains(q) ||
                entry.language.lowercase().contains(q) ||
                entry.authors.any { it.lowercase().contains(q) }
            matchesRepo && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvOverscan.Horizontal,
            end = TvOverscan.Horizontal,
            top = 4.dp,
            bottom = TvOverscan.Vertical
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "catalog_filter_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Eklenti Kataloğu (${filteredCatalog.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                TvTextInputBox(
                    value = catalogQuery,
                    onValueChange = onCatalogQueryChange,
                    placeholder = "Katalogda eklenti adı, dil veya geliştirici ara...",
                    imeAction = ImeAction.Search,
                    modifier = Modifier.testTag("catalog_search_input")
                )
                if (repositories.size > 1) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.focusRestorer()
                    ) {
                        CinandroFilterChip(
                            selected = selectedRepoFilterId == null,
                            containerColor = CinandroColors.Background,
                            onClick = { onSelectRepoFilterId(null) }
                        ) {
                            Text("Tüm Repolar (${catalogPlugins.size})")
                        }
                        repositories.forEach { repo ->
                            val count = catalogPlugins.count { it.repoId == repo.repoId }
                            CinandroFilterChip(
                                selected = selectedRepoFilterId == repo.repoId,
                                containerColor = CinandroColors.Background,
                                onClick = { onSelectRepoFilterId(repo.repoId) }
                            ) {
                                Text("${repo.name} ($count)")
                            }
                        }
                    }
                }
            }
        }

        if (filteredCatalog.isEmpty()) {
            item(key = "catalog_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (catalogPlugins.isEmpty()) {
                            "Katalogda henüz eklenti yok. Önce Repolar sekmesinden bir repository ekleyin."
                        } else {
                            "Arama veya depo filtresiyle eşleşen eklenti bulunamadı."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinandroColors.TextSecondary
                    )
                    if (catalogPlugins.isEmpty()) {
                        CinandroButton(onClick = onOpenRepos) {
                            Text("Repository Ekle")
                        }
                    }
                }
            }
        } else {
            items(filteredCatalog, key = { "${it.repoId}_${it.id}" }) { entry ->
                val installed = installedById[entry.id]
                val hasUpdate = installed != null && entry.version > installed.version
                val isBusy = (installState as? PluginInstallState.Downloading)?.pluginId == entry.id ||
                    (installState as? PluginInstallState.Verifying)?.pluginId == entry.id
                val statusInfo = PluginStatus.fromCode(entry.status)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Surface, RoundedCornerShape(14.dp))
                        .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(14.dp))
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = CinandroColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "v${entry.version}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.PrimaryAmber
                            )
                            Text(
                                text = statusInfo.labelTr,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (entry.status == 0) CinandroColors.CrimsonAlert else CinandroColors.EmeraldWatched
                            )
                            if (installed != null) {
                                Text(
                                    text = if (hasUpdate) "Güncelleme Mevcut" else "Kurulu",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (hasUpdate) CinandroColors.PrimaryAmber else CinandroColors.EmeraldWatched
                                )
                            }
                        }

                        if (entry.description.isNotBlank()) {
                            Text(
                                text = entry.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinandroColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val authorsText = entry.authors.joinToString(", ").ifBlank { entry.repoName }
                        val detailsLine = buildList {
                            add("Dil: ${entry.language}")
                            add("Geliştirici: $authorsText")
                            add("Repo: ${entry.repoName}")
                            add("API v${entry.apiVersion}")
                            if (entry.fileSize > 0L) add("${(entry.fileSize / 1024L).coerceAtLeast(1L)} KB")
                        }.joinToString(" · ")
                        Text(
                            text = detailsLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            installed == null -> {
                                CinandroButton(
                                    enabled = !isBusy,
                                    onClick = { onInstallOrUpdate(entry) },
                                    modifier = Modifier.testTag("install_plugin_${entry.id}")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = if (isBusy) "Kuruluyor..." else "Kur",
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                }
                            }
                            hasUpdate -> {
                                CinandroButton(
                                    enabled = !isBusy,
                                    onClick = { onInstallOrUpdate(entry) },
                                    modifier = Modifier.testTag("update_plugin_${entry.id}")
                                ) {
                                    Icon(Icons.Filled.Update, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = if (isBusy) "Güncelleniyor..." else "Güncelle",
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                }
                            }
                            else -> {
                                CinandroOutlinedButton(
                                    onClick = { onUninstall(entry.id, entry.name) },
                                    borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.65f),
                                    focusedBorderColor = CinandroColors.CrimsonAlert,
                                    modifier = Modifier.testTag("catalog_uninstall_${entry.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = CinandroColors.EmeraldWatched,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text("Kaldır", modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepositoriesTabContent(
    repositories: List<SourceRepository>,
    repoInputDraft: String,
    onRepoInputChange: (String) -> Unit,
    isTesting: Boolean,
    isAdding: Boolean,
    isRefreshingAll: Boolean,
    refreshingRepoId: String?,
    lastTestResult: RepoConnectionTestResult?,
    onTestConnection: () -> Unit,
    onAddRepository: () -> Unit,
    onRefreshAll: () -> Unit,
    onRefreshRepo: (SourceRepository) -> Unit,
    onOpenCatalogForRepo: (String) -> Unit,
    onRemoveRepo: (SourceRepository) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TvOverscan.Horizontal,
            end = TvOverscan.Horizontal,
            top = 4.dp,
            bottom = TvOverscan.Vertical
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "repo_add_and_test") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HTTPS Repository Ekle ve Test Et",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.TextPrimary
                    )
                    if (repositories.isNotEmpty()) {
                        CinandroOutlinedButton(
                            enabled = !isRefreshingAll,
                            onClick = onRefreshAll,
                            modifier = Modifier.testTag("refresh_all_repos_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (isRefreshingAll) "Yenileniyor..." else "Tümünü Yenile",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "CloudStream uyumlu HTTPS repo.json / plugins.json bağlantısı veya kısa kod girin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )

                TvTextInputBox(
                    value = repoInputDraft,
                    onValueChange = onRepoInputChange,
                    placeholder = "https://ornek.com/repo.json veya kısa kod",
                    imeAction = ImeAction.Done,
                    onSubmit = onAddRepository,
                    modifier = Modifier.testTag("plugins_repo_url_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.focusRestorer()
                ) {
                    CinandroOutlinedButton(
                        enabled = !isTesting && repoInputDraft.isNotBlank(),
                        onClick = onTestConnection,
                        modifier = Modifier.testTag("test_repo_connection_button")
                    ) {
                        Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (isTesting) "Test Ediliyor..." else "Bağlantıyı Test Et",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    CinandroButton(
                        enabled = !isAdding && repoInputDraft.isNotBlank(),
                        onClick = onAddRepository,
                        modifier = Modifier.testTag("plugins_add_repo_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (isAdding) "Ekleniyor..." else "Repository Ekle",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }

                lastTestResult?.let { test ->
                    val accent = if (test.success) CinandroColors.EmeraldWatched else CinandroColors.CrimsonAlert
                    val msg = if (test.success) {
                        "Bağlantı başarılı (${test.latencyMs} ms) · ${test.repoName} · ${test.pluginCount} eklenti bulundu."
                    } else {
                        "Bağlantı başarısız (${test.latencyMs} ms): ${test.errorMessage ?: "Bilinmeyen hata"}"
                    }
                    PluginStatusStrip(text = msg, accentColor = accent)
                }
            }
        }

        items(repositories, key = { it.repoId }) { repo ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = repo.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = CinandroColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = repo.resolvedRepoUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (repo.description.isNotBlank()) {
                            Text(
                                text = repo.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinandroColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Text(
                        text = if (repo.isConnected) "Bağlı · ${repo.pluginCount} eklenti" else "Erişilemedi",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (repo.isConnected) CinandroColors.EmeraldWatched else CinandroColors.CrimsonAlert
                    )
                }

                if (!repo.lastError.isNullOrBlank()) {
                    Text(
                        text = "Hata: ${repo.lastError}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.CrimsonAlert
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.focusRestorer()
                ) {
                    CinandroButton(
                        onClick = { onOpenCatalogForRepo(repo.repoId) },
                        modifier = Modifier.testTag("open_catalog_${repo.repoId}")
                    ) {
                        Text("Katalog (${repo.pluginCount})")
                    }

                    CinandroOutlinedButton(
                        enabled = refreshingRepoId != repo.repoId,
                        onClick = { onRefreshRepo(repo) },
                        modifier = Modifier.testTag("plugins_refresh_repo_${repo.repoId}")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (refreshingRepoId == repo.repoId) "Yenileniyor..." else "Yenile",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    CinandroOutlinedButton(
                        onClick = { onRemoveRepo(repo) },
                        borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.65f),
                        focusedBorderColor = CinandroColors.CrimsonAlert,
                        modifier = Modifier.testTag("plugins_remove_repo_${repo.repoId}")
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = CinandroColors.CrimsonAlert,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Sil", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}
