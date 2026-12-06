@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.RepoSourceItem
import com.cinandro.tv.domain.model.SourceRepository
import com.cinandro.tv.domain.player.EmbedPlayerCatalog
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.components.TvTextInputBox
import com.cinandro.tv.ui.theme.CinandroColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.cloudStreamRepoSettingsItems(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    scope: CoroutineScope,
    repoInputDraft: String,
    onRepoInputChange: (String) -> Unit,
    isAddingRepo: Boolean,
    onSetAddingRepo: (Boolean) -> Unit,
    refreshingRepoId: String?,
    onSetRefreshingRepoId: (String?) -> Unit,
    selectedRepoFilterId: String?,
    onSelectRepoFilterId: (String?) -> Unit,
    sourceSearchQuery: String,
    onSourceSearchQueryChange: (String) -> Unit,
    editingTemplateSourceId: String?,
    onSetEditingTemplateSourceId: (String?) -> Unit,
    repoStatusMessage: String?,
    onSetRepoStatusMessage: (String?) -> Unit,
    onOpenPluginsManager: () -> Unit = {}
) {
    val allOrderedSources = snapshot.repoSources
        .sortedWith(compareBy<RepoSourceItem> { it.sortOrder }.thenBy { it.name })
    val globalRankMap = allOrderedSources
        .mapIndexed { idx, src -> src.sourceId to idx }
        .toMap()

    val filteredSources = allOrderedSources.filter { src ->
        val matchesRepo = selectedRepoFilterId == null || src.repoId == selectedRepoFilterId
        val q = sourceSearchQuery.trim().lowercase()
        val matchesQuery = q.isEmpty() ||
            src.name.lowercase().contains(q) ||
            src.repoName.lowercase().contains(q) ||
            src.languagesLabel.lowercase().contains(q)
        matchesRepo && matchesQuery
    }

    item(key = "cloudstream_repo_header_and_add") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CloudStream Kaynak Repoları",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                CinandroOutlinedButton(
                    onClick = onOpenPluginsManager,
                    modifier = Modifier.testTag("settings_open_plugins_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Extension,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Eklentiler (${snapshot.installedPlugins.size})",
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
            Text(
                text = "HTTPS CloudStream repo.json / plugins.json URL'si veya kısa kodu ekleyerek kaynak listesi içe aktarın. Kurulu ve etkin eklentileri Eklentiler ekranından tek tek yönetebilirsiniz.",
                style = MaterialTheme.typography.bodyMedium,
                color = CinandroColors.TextSecondary
            )

            val submitAddRepo: () -> Unit = {
                if (!isAddingRepo && repoInputDraft.isNotBlank()) {
                    scope.launch {
                        onSetAddingRepo(true)
                        onSetRepoStatusMessage(null)
                        val res = repository.addCloudStreamRepository(repoInputDraft)
                        onSetAddingRepo(false)
                        res.fold(
                            onSuccess = { added ->
                                onRepoInputChange("")
                                onSetRepoStatusMessage("\"${added.name}\" reposu eklendi ve kaynakları listeye aktarıldı.")
                            },
                            onFailure = { err ->
                                onSetRepoStatusMessage(err.message ?: "Repo eklenemedi.")
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    RepoInputField(
                        label = "Repo URL veya Kısa Kod",
                        value = repoInputDraft,
                        onValueChange = onRepoInputChange,
                        placeholder = "https://.../repo.json veya kısa kod (ör. megarepo)",
                        imeAction = ImeAction.Done,
                        onSubmit = submitAddRepo,
                        modifier = Modifier.testTag("repo_input_field")
                    )
                }
                CinandroOutlinedButton(
                    enabled = !isAddingRepo && repoInputDraft.isNotBlank(),
                    onClick = {
                        scope.launch {
                            onSetRepoStatusMessage("Bağlantı test ediliyor...")
                            val test = repository.testCloudStreamRepository(repoInputDraft)
                            onSetRepoStatusMessage(
                                if (test.success) {
                                    "Bağlantı başarılı (${test.latencyMs} ms): ${test.repoName} · ${test.pluginCount} eklenti"
                                } else {
                                    "Bağlantı hatası: ${test.errorMessage ?: "Erişilemedi"}"
                                }
                            )
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    modifier = Modifier.testTag("settings_test_repo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.NetworkCheck,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Test Et", modifier = Modifier.padding(start = 6.dp))
                }
                CinandroButton(
                    enabled = !isAddingRepo && repoInputDraft.isNotBlank(),
                    onClick = submitAddRepo,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier.testTag("add_repo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isAddingRepo) "Ekleniyor..." else "Repo Ekle",
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            if (!repoStatusMessage.isNullOrBlank()) {
                Text(
                    text = repoStatusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber
                )
            }

            if (snapshot.repositories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                        .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Henüz ekli bir CloudStream reposu yok. Yukarıya bir repo URL'si veya kısa kodu yazıp Repo Ekle'ye basın.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextMuted
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    snapshot.repositories.forEach { repo ->
                        val repoSources = allOrderedSources.filter { it.repoId == repo.repoId }
                        val enabledCount = repoSources.count { it.isEnabled }
                        RepoSummaryCard(
                            repo = repo,
                            enabledCount = enabledCount,
                            totalCount = repoSources.size,
                            isRefreshing = refreshingRepoId == repo.repoId,
                            onRefresh = {
                                scope.launch {
                                    onSetRefreshingRepoId(repo.repoId)
                                    val res = repository.refreshCloudStreamRepository(repo.repoId)
                                    onSetRefreshingRepoId(null)
                                    onSetRepoStatusMessage(
                                        res.fold(
                                            onSuccess = { cnt -> "\"${repo.name}\" yenilendi ($cnt kaynak)." },
                                            onFailure = { err -> "\"${repo.name}\" yenileme hatası: ${err.message}" }
                                        )
                                    )
                                }
                            },
                            onEnableAll = {
                                scope.launch {
                                    repository.setAllRepoSourcesEnabled(repo.repoId, true)
                                }
                            },
                            onDisableAll = {
                                scope.launch {
                                    repository.setAllRepoSourcesEnabled(repo.repoId, false)
                                }
                            },
                            onRemove = {
                                scope.launch {
                                    if (selectedRepoFilterId == repo.repoId) {
                                        onSelectRepoFilterId(null)
                                    }
                                    repository.removeCloudStreamRepository(repo.repoId)
                                    onSetRepoStatusMessage("\"${repo.name}\" reposu kaldırıldı.")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (allOrderedSources.isNotEmpty()) {
        item(key = "cloudstream_sources_filter_bar") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Repo Kaynak Listesi & Öncelik Sırası",
                            style = MaterialTheme.typography.titleLarge,
                            color = CinandroColors.TextPrimary
                        )
                        Text(
                            text = "${allOrderedSources.count { it.isEnabled }} / ${allOrderedSources.size} kaynak aktif · Yukarı/Aşağı ile oynatıcı sırasını belirleyin",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                }

                if (snapshot.repositories.size > 1) {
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
                            Text("Tüm Repolar (${allOrderedSources.size})")
                        }
                        snapshot.repositories.forEach { repo ->
                            val count = allOrderedSources.count { it.repoId == repo.repoId }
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

                if (allOrderedSources.size > 6) {
                    RepoInputField(
                        label = "Kaynaklarda Ara",
                        value = sourceSearchQuery,
                        onValueChange = onSourceSearchQueryChange,
                        placeholder = "Kaynak adı, repo veya dil (ör. TR)...",
                        imeAction = ImeAction.Search
                    )
                }
            }
        }

        items(
            items = filteredSources,
            key = { "repo_src_${it.sourceId}" }
        ) { source ->
            val globalIndex = globalRankMap[source.sourceId] ?: 0
            RepoSourceManagementRow(
                source = source,
                rankNumber = globalIndex + 1,
                canMoveUp = globalIndex > 0,
                canMoveDown = globalIndex < allOrderedSources.lastIndex,
                isEditingTemplate = editingTemplateSourceId == source.sourceId,
                onToggleEnabled = { nextEnabled ->
                    scope.launch {
                        repository.toggleRepoSource(source.sourceId, nextEnabled)
                    }
                },
                onMoveUp = {
                    scope.launch {
                        repository.moveRepoSourcePriority(source.sourceId, moveUp = true)
                    }
                },
                onMoveDown = {
                    scope.launch {
                        repository.moveRepoSourcePriority(source.sourceId, moveUp = false)
                    }
                },
                onToggleTemplateEditor = {
                    onSetEditingTemplateSourceId(
                        if (editingTemplateSourceId == source.sourceId) null else source.sourceId
                    )
                },
                onSaveTemplate = { newTemplate ->
                    scope.launch {
                        repository.updateRepoSourceTemplate(source.sourceId, newTemplate)
                        onSetEditingTemplateSourceId(null)
                        onSetRepoStatusMessage("\"${source.name}\" için oynatma şablonu güncellendi.")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepoSummaryCard(
    repo: SourceRepository,
    enabledCount: Int,
    totalCount: Int,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onEnableAll: () -> Unit,
    onDisableAll: () -> Unit,
    onRemove: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CinandroColors.Background, RoundedCornerShape(12.dp))
            .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
            .padding(16.dp),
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
                Text(
                    text = repo.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinandroColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (repo.inputOrShortcode != repo.resolvedRepoUrl) {
                        "Kod: ${repo.inputOrShortcode} → ${repo.resolvedRepoUrl}"
                    } else {
                        repo.resolvedRepoUrl
                    },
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
                text = "$enabledCount / $totalCount aktif",
                style = MaterialTheme.typography.labelMedium,
                color = CinandroColors.EmeraldWatched,
                modifier = Modifier.padding(start = 12.dp)
            )
        }

        if (!repo.lastError.isNullOrBlank()) {
            Text(
                text = "Son eşitleme uyarısı: ${repo.lastError}",
                style = MaterialTheme.typography.labelMedium,
                color = CinandroColors.CrimsonAlert
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.focusRestorer()
        ) {
            CinandroOutlinedButton(
                enabled = !isRefreshing,
                onClick = onRefresh,
                modifier = Modifier.testTag("refresh_repo_${repo.repoId}")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = if (isRefreshing) "Yenileniyor..." else "Yenile",
                    modifier = Modifier.padding(start = 6.dp)
                )
            }

            CinandroOutlinedButton(
                onClick = onEnableAll
            ) {
                Text("Tümünü Aç")
            }

            CinandroOutlinedButton(
                onClick = onDisableAll
            ) {
                Text("Tümünü Kapat")
            }

            CinandroOutlinedButton(
                onClick = onRemove,
                borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.65f),
                focusedBorderColor = CinandroColors.CrimsonAlert,
                modifier = Modifier.testTag("remove_repo_${repo.repoId}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    tint = CinandroColors.CrimsonAlert,
                    modifier = Modifier.size(16.dp)
                )
                Text("Kaldır", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun RepoSourceManagementRow(
    source: RepoSourceItem,
    rankNumber: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isEditingTemplate: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleTemplateEditor: () -> Unit,
    onSaveTemplate: (String) -> Unit
) {
    var templateDraft by remember(source.sourceId, source.customUrlTemplate) {
        mutableStateOf(source.customUrlTemplate)
    }

    val isDirectStream = EmbedPlayerCatalog.isDirectStreamUrl(source.effectiveTemplate)
    val playabilityLabel = when {
        isDirectStream -> "Doğrudan Akış"
        source.hasExplicitTemplate -> "Özel Şablon"
        source.isSearchFallbackTemplate -> "Web Arama"
        else -> "Şablon Gerekli"
    }
    val playabilityColor = when {
        isDirectStream || source.hasExplicitTemplate -> CinandroColors.EmeraldWatched
        source.isSearchFallbackTemplate -> CinandroColors.PrimaryAmber
        else -> CinandroColors.TextMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CinandroColors.Surface, RoundedCornerShape(14.dp))
            .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "#$rankNumber",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.PrimaryAmber
                    )
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (source.isEnabled) CinandroColors.TextPrimary else CinandroColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val metaParts = buildList {
                    add(source.repoName)
                    if (source.languagesLabel.isNotBlank()) add(source.languagesLabel)
                    if (source.tvTypesCsv.isNotBlank()) add(source.tvTypesCsv.replace(",", " · "))
                    add(playabilityLabel)
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = playabilityColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val previewUrl = source.effectiveTemplate
                if (previewUrl.isNotBlank()) {
                    Text(
                        text = previewUrl,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinandroFilterChip(
                    selected = source.isEnabled,
                    containerColor = CinandroColors.Background,
                    onClick = { onToggleEnabled(!source.isEnabled) },
                    modifier = Modifier.testTag("toggle_source_${source.sourceId}")
                ) {
                    Text(if (source.isEnabled) "Aktif" else "Pasif")
                }

                CinandroOutlinedButton(
                    enabled = canMoveUp,
                    onClick = onMoveUp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("move_up_${source.sourceId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = "${source.name} önceliğini artır"
                    )
                }

                CinandroOutlinedButton(
                    enabled = canMoveDown,
                    onClick = onMoveDown,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("move_down_${source.sourceId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "${source.name} önceliğini azalt"
                    )
                }

                CinandroOutlinedButton(
                    onClick = onToggleTemplateEditor,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("edit_template_${source.sourceId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("Şablon", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }

        if (isEditingTemplate) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RepoInputField(
                    label = "Özel Web / Embed / Akış Şablonu ({id}, {title}, {season}, {episode})",
                    value = templateDraft,
                    onValueChange = { templateDraft = it },
                    placeholder = "https://ornek.com/embed/{id} veya https://cdn.ornek.com/stream.m3u8",
                    imeAction = ImeAction.Done,
                    onSubmit = { onSaveTemplate(templateDraft) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CinandroButton(
                        onClick = { onSaveTemplate(templateDraft) }
                    ) {
                        Text("Şablonu Kaydet")
                    }
                    if (templateDraft.isNotBlank()) {
                        CinandroOutlinedButton(
                            onClick = {
                                templateDraft = ""
                                onSaveTemplate("")
                            }
                        ) {
                            Text("Temizle")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepoInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    onSubmit: (() -> Unit)? = null
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = CinandroColors.TextSecondary
        )
        TvTextInputBox(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            imeAction = imeAction,
            onSubmit = onSubmit
        )
    }
}
