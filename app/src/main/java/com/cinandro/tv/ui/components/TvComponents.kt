@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.SubcomposeAsyncImage
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.util.Locale

fun tmdbImageUrl(path: String?, size: String = "w500"): String? {
    if (path.isNullOrBlank()) return null
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    val normalized = if (path.startsWith("/")) path else "/$path"
    return "https://image.tmdb.org/t/p/$size$normalized"
}

/**
 * Pivot BringIntoViewSpec keeping focused TV cards anchored comfortably inside the left
 * overscan zone instead of snapping abruptly to screen boundaries.
 */
object TvPivotBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float
    ): Float {
        val targetOffset = containerSize * 0.14f
        val trailingSpace = containerSize - targetOffset
        return if (size > trailingSpace) {
            offset - (containerSize - size)
        } else {
            offset - targetOffset
        }
    }
}

@Composable
fun ProvideTvPivotScroll(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides TvPivotBringIntoViewSpec,
        content = content
    )
}

@Composable
fun TvSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = TvOverscan.Horizontal),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = CinandroColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = CinandroColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TvPosterCard(
    media: MediaItem,
    affinityPercent: Int? = null,
    subtitleOverride: String? = null,
    progressRatio: Float = 0f,
    isWatched: Boolean = false,
    inWatchlist: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 196.dp
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Card(
            onClick = onClick,
            shape = CardDefaults.shape(shape = shape),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                border = Border(
                    border = BorderStroke(1.dp, CinandroColors.HairlineBorder),
                    shape = shape
                ),
                focusedBorder = Border(
                    border = BorderStroke(2.dp, CinandroColors.PrimaryAmber),
                    shape = shape
                )
            ),
            colors = CardDefaults.colors(
                containerColor = CinandroColors.Surface,
                focusedContainerColor = CinandroColors.SurfaceFocused
            ),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val imageUrl = tmdbImageUrl(media.posterPath, "w500")
                SubcomposeAsyncImage(
                    model = imageUrl,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        PosterFallbackBox(title = media.title)
                    },
                    error = {
                        PosterFallbackBox(title = media.title)
                    }
                )

                // Measured dark scrim at bottom for legibility
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(76.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, CinandroColors.ScrimBottom)
                            )
                        )
                )

                // Functional state icon only (watched / watchlist) — zero pill clutter
                if (isWatched || inWatchlist) {
                    Icon(
                        imageVector = if (isWatched) Icons.Filled.CheckCircle else Icons.Filled.Bookmark,
                        contentDescription = if (isWatched) "İzlendi" else "İzleme Listemde",
                        tint = if (isWatched) CinandroColors.EmeraldWatched else CinandroColors.PrimaryAmber,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }

                // Bottom watch progress bar when in progress
                if (progressRatio > 0.02f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.2f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressRatio.coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(CinandroColors.PrimaryAmber)
                        )
                    }
                }
            }
        }

        // Clean unboxed text metadata below poster (Zero-Pill Rule)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = media.title,
                style = MaterialTheme.typography.titleMedium,
                color = CinandroColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaParts = buildList {
                if (media.releaseYear > 0) add(media.releaseYear.toString())
                add(media.mediaType.turkishLabel)
                add("★ ${String.format(Locale.US, "%.1f", media.voteAverage)}")
                if (affinityPercent != null) add("%$affinityPercent Uyum")
            }
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = if (affinityPercent != null) CinandroColors.PrimaryAmber else CinandroColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitleOverride.isNullOrBlank()) {
                Text(
                    text = subtitleOverride,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TvPersonCard(
    id: Int,
    name: String,
    role: PersonRole,
    profilePath: String?,
    affinityPercent: Int?,
    isFavorite: Boolean,
    watchedCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(shape = shape),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, CinandroColors.HairlineBorder),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, CinandroColors.PrimaryAmber),
                shape = shape
            )
        ),
        colors = CardDefaults.colors(
            containerColor = CinandroColors.Surface,
            focusedContainerColor = CinandroColors.SurfaceFocused
        ),
        modifier = modifier.width(210.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(CinandroColors.Background),
                contentAlignment = Alignment.Center
            ) {
                val avatarUrl = tmdbImageUrl(profilePath, "w185")
                SubcomposeAsyncImage(
                    model = avatarUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = CinandroColors.TextMuted,
                            modifier = Modifier.size(28.dp)
                        )
                    },
                    error = {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = CinandroColors.TextMuted,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isFavorite) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "Favori",
                            tint = CinandroColors.CrimsonAlert,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                val sub = buildList {
                    add(role.labelTr)
                    if (affinityPercent != null) add("%$affinityPercent")
                    if (watchedCount > 0) add("$watchedCount yapım")
                }.joinToString(" · ")
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PosterFallbackBox(title: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(CinandroColors.Surface, CinandroColors.Background)
                )
            )
            .padding(14.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Movie,
            contentDescription = null,
            tint = CinandroColors.TextMuted.copy(alpha = 0.5f),
            modifier = Modifier
                .size(32.dp)
                .align(Alignment.TopStart)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = CinandroColors.TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart)
        )
    }
}

@Composable
fun TvHorizontalShelf(
    title: String,
    subtitle: String? = null,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvSectionHeader(title = title, subtitle = subtitle)
        ProvideTvPivotScroll {
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                content = content
            )
        }
    }
}
