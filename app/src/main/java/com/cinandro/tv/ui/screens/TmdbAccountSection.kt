@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.TmdbAccountSyncSummary
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.components.TvTextInputBox
import com.cinandro.tv.ui.theme.CinandroColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class TmdbAccountSettingsState {
    var tmdbUserDraft by mutableStateOf("")
    var tmdbPassDraft by mutableStateOf("")
    var tmdbWorking by mutableStateOf(false)
    var tmdbStatusText by mutableStateOf<String?>(null)
    var tmdbIsError by mutableStateOf(false)
    var lastSyncSummary by mutableStateOf<TmdbAccountSyncSummary?>(null)
}

@Composable
fun rememberTmdbAccountSettingsState(): TmdbAccountSettingsState =
    remember { TmdbAccountSettingsState() }

fun LazyListScope.tmdbAccountSettingsItems(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    scope: CoroutineScope,
    state: TmdbAccountSettingsState,
    onOpenConnectionSettings: () -> Unit
) {
    val prefs = snapshot.preferences
    val tmdbConnected = prefs.tmdbSessionId.isNotBlank() && prefs.tmdbAccountId > 0

    item(key = "tmdb_account_section") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = CinandroColors.PrimaryAmber,
                    modifier = Modifier.size(28.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "TMDB.org Hesap & Otomatik Senkronizasyon",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "İzleme listeniz, izledikleriniz ve puanlarınız değişiklik anında TMDB'ye gönderilir; uygulama açılışında çift yönlü eşitlenir",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                }
            }

            if (prefs.tmdbApiKey.isBlank()) {
                Text(
                    text = "TMDB hesabınızı bağlamak için aşağıdaki Bağlantı Ayarları bölümünden TMDB v3 API Anahtarınızı kaydedin.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinandroColors.PrimaryAmber
                )
                CinandroOutlinedButton(
                    onClick = onOpenConnectionSettings,
                    modifier = Modifier.testTag("tmdb_scroll_to_connection_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("TMDB API Anahtarını Ayarla", modifier = Modifier.padding(start = 6.dp))
                }
            } else if (tmdbConnected) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Bağlı TMDB Hesabı: @${prefs.tmdbUsername.ifBlank { "Kullanıcı" }}",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.EmeraldWatched
                    )
                    Text(
                        text = "Hesap ID: #${prefs.tmdbAccountId} · Otomatik Senkronizasyon Aktif (Anlık + Açılışta)",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.TextSecondary
                    )
                    Text(
                        text = "Yerel Kayıtlar: ${snapshot.interactions.count { it.isWatched }} izlenen · ${snapshot.interactions.count { it.inWatchlist }} izleme listesi · ${snapshot.favorites.size} favori kişi",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                    state.lastSyncSummary?.let { sum ->
                        Text(
                            text = "Son Eşitleme: ${sum.pulledWatchlistCount} liste öğesi, ${sum.pulledWatchedCount} izlenen, ${sum.pulledRatedCount} puan alındı · ${sum.pushedCount} yerel kayıt TMDB'ye gönderildi",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.PrimaryAmber
                        )
                    }
                }

                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CinandroButton(
                        enabled = !state.tmdbWorking,
                        onClick = {
                            scope.launch {
                                state.tmdbWorking = true
                                state.tmdbIsError = false
                                state.tmdbStatusText = null
                                repository.syncTmdbAccountData()
                                    .onSuccess { summary ->
                                        state.lastSyncSummary = summary
                                        state.tmdbStatusText =
                                            "TMDB eşitlemesi tamamlandı (${summary.pulledWatchlistCount} liste, ${summary.pulledWatchedCount} izlenen, ${summary.pulledRatedCount} puan çekildi; ${summary.pushedCount} kayıt gönderildi)."
                                    }
                                    .onFailure { err ->
                                        state.tmdbIsError = true
                                        state.tmdbStatusText = err.message ?: "TMDB eşitlemesi başarısız."
                                    }
                                state.tmdbWorking = false
                            }
                        },
                        modifier = Modifier.testTag("tmdb_sync_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (state.tmdbWorking) "Eşitleniyor..." else "Şimdi Eşitle",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    CinandroOutlinedButton(
                        enabled = !state.tmdbWorking,
                        onClick = {
                            scope.launch {
                                state.tmdbWorking = true
                                repository.disconnectTmdbAccount()
                                state.lastSyncSummary = null
                                state.tmdbIsError = false
                                state.tmdbStatusText = "TMDB hesap bağlantısı kaldırıldı."
                                state.tmdbWorking = false
                            }
                        },
                        borderColor = CinandroColors.CrimsonAlert,
                        focusedBorderColor = CinandroColors.CrimsonAlert,
                        modifier = Modifier.testTag("tmdb_disconnect_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LinkOff,
                            contentDescription = null,
                            tint = CinandroColors.CrimsonAlert,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Bağlantıyı Kes", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            } else {
                val submitTmdbConnect: () -> Unit = submitTmdb@{
                    if (state.tmdbWorking) return@submitTmdb
                    if (state.tmdbUserDraft.isBlank() || state.tmdbPassDraft.isBlank()) {
                        state.tmdbIsError = true
                        state.tmdbStatusText = "Lütfen TMDB kullanıcı adı ve şifrenizi girin."
                        return@submitTmdb
                    }
                    scope.launch {
                        state.tmdbWorking = true
                        state.tmdbIsError = false
                        state.tmdbStatusText = null
                        repository.connectTmdbAccount(state.tmdbUserDraft.trim(), state.tmdbPassDraft)
                            .onSuccess { (tmdbSession, summary) ->
                                state.tmdbPassDraft = ""
                                state.lastSyncSummary = summary
                                state.tmdbStatusText = if (summary != null) {
                                    "TMDB hesabı bağlandı (@${tmdbSession.username}) ve veriler otomatik eşitlendi (${summary.pulledWatchlistCount} liste, ${summary.pulledWatchedCount} izlenen)."
                                } else {
                                    "TMDB hesabı bağlandı: @${tmdbSession.username}."
                                }
                            }
                            .onFailure { err ->
                                state.tmdbIsError = true
                                state.tmdbStatusText = err.message ?: "TMDB oturumu açılamadı."
                            }
                        state.tmdbWorking = false
                    }
                }

                TvTextInputBox(
                    value = state.tmdbUserDraft,
                    onValueChange = { state.tmdbUserDraft = it },
                    placeholder = "TMDB.org kullanıcı adı...",
                    imeAction = ImeAction.Next,
                    modifier = Modifier.testTag("tmdb_username_input")
                )
                TvTextInputBox(
                    value = state.tmdbPassDraft,
                    onValueChange = { state.tmdbPassDraft = it },
                    placeholder = "TMDB.org şifresi...",
                    isPassword = true,
                    imeAction = ImeAction.Done,
                    onSubmit = submitTmdbConnect,
                    modifier = Modifier.testTag("tmdb_password_input")
                )

                CinandroButton(
                    enabled = !state.tmdbWorking,
                    onClick = submitTmdbConnect,
                    modifier = Modifier.testTag("tmdb_connect_button")
                ) {
                    Text(if (state.tmdbWorking) "Bağlanıyor ve Eşitleniyor..." else "TMDB Hesabını Bağla ve Eşitle")
                }
            }

            if (!state.tmdbStatusText.isNullOrBlank()) {
                Text(
                    text = state.tmdbStatusText!!,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (state.tmdbIsError) CinandroColors.CrimsonAlert else CinandroColors.EmeraldWatched
                )
            }
        }
    }
}
