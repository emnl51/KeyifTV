@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Text
import coil3.compose.SubcomposeAsyncImage
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun KeyifTvPlaySymbol(
    modifier: Modifier = Modifier,
    innerCutoutColor: Color = CinandroColors.Background
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sx = w / 24f
        val sy = h / 24f

        val outerPath = Path().apply {
            moveTo(6.0f * sx, 3.6f * sy)
            lineTo(20.6f * sx, 12.0f * sy)
            lineTo(6.0f * sx, 20.4f * sy)
            close()
        }
        drawPath(
            path = outerPath,
            color = CinandroColors.PrimaryAmber,
            style = Stroke(
                width = 1.6f * minOf(sx, sy),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        val topFacet = Path().apply {
            moveTo(6.0f * sx, 3.6f * sy)
            lineTo(20.6f * sx, 12.0f * sy)
            lineTo(15.8f * sx, 12.0f * sy)
            lineTo(9.2f * sx, 8.2f * sy)
            close()
        }
        drawPath(path = topFacet, color = Color(0xFFFBBF24))

        val leftFacet = Path().apply {
            moveTo(6.0f * sx, 3.6f * sy)
            lineTo(9.2f * sx, 8.2f * sy)
            lineTo(9.2f * sx, 15.8f * sy)
            lineTo(6.0f * sx, 20.4f * sy)
            close()
        }
        drawPath(path = leftFacet, color = CinandroColors.PrimaryAmber)

        val bottomFacet = Path().apply {
            moveTo(6.0f * sx, 20.4f * sy)
            lineTo(9.2f * sx, 15.8f * sy)
            lineTo(15.8f * sx, 12.0f * sy)
            lineTo(20.6f * sx, 12.0f * sy)
            close()
        }
        drawPath(path = bottomFacet, color = CinandroColors.PrimaryAmberDim)

        val innerCutout = Path().apply {
            moveTo(9.2f * sx, 8.2f * sy)
            lineTo(15.8f * sx, 12.0f * sy)
            lineTo(9.2f * sx, 15.8f * sy)
            close()
        }
        drawPath(path = innerCutout, color = innerCutoutColor)
        drawPath(
            path = innerCutout,
            color = innerCutoutColor,
            style = Stroke(
                width = 0.7f * minOf(sx, sy),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

fun tmdbImageUrl(path: String?, size: String = "w500"): String? =
    com.cinandro.tv.config.ProjectApiConfig.tmdbImageUrl(path, size)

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
        CinandroCard(
            onClick = onClick,
            shape = shape,
            focusedScale = 1.06f,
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
    CinandroCard(
        onClick = onClick,
        shape = shape,
        focusedScale = 1.05f,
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
    content: LazyListScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvSectionHeader(title = title, subtitle = subtitle)
        TvHoverScrollableRow(content = content)
    }
}

@Composable
fun TvHoverScrollableRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = TvOverscan.Horizontal),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(TvOverscan.CardGap),
    content: LazyListScope.() -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isShelfHovered by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        when (event.type) {
                            PointerEventType.Enter -> isShelfHovered = true
                            PointerEventType.Exit -> isShelfHovered = false
                            PointerEventType.Scroll -> {
                                val deltaX = event.changes.firstOrNull()?.scrollDelta?.x ?: 0f
                                if (deltaX != 0f) {
                                    scope.launch {
                                        listState.scrollBy(deltaX * 80f)
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        ProvideTvPivotScroll {
            LazyRow(
                state = listState,
                contentPadding = contentPadding,
                horizontalArrangement = horizontalArrangement,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                content = content
            )
        }

        AnimatedVisibility(
            visible = isShelfHovered && listState.canScrollBackward,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CinandroColors.Surface.copy(alpha = 0.92f))
                    .border(1.dp, CinandroColors.PrimaryAmber.copy(alpha = 0.7f), CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        scope.launch {
                            listState.animateScrollBy(-540f)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Sola kaydır",
                    tint = CinandroColors.PrimaryAmber,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isShelfHovered && listState.canScrollForward,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CinandroColors.Surface.copy(alpha = 0.92f))
                    .border(1.dp, CinandroColors.PrimaryAmber.copy(alpha = 0.7f), CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable {
                        scope.launch {
                            listState.animateScrollBy(540f)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Sağa kaydır",
                    tint = CinandroColors.PrimaryAmber,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
fun CinandroButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = CinandroColors.PrimaryAmber,
    contentColor: Color = Color(0xFF0B0E14),
    focusedContainerColor: Color = Color(0xFFFBBF24),
    focusedContentColor: Color = Color(0xFF0B0E14),
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    shape: Shape = RoundedCornerShape(50),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.04f else 1f,
        label = "cinandroBtnScale"
    )
    val bgColor = when {
        !enabled -> containerColor.copy(alpha = 0.38f)
        isFocused -> focusedContainerColor
        isHovered -> focusedContainerColor.copy(alpha = 0.92f)
        else -> containerColor
    }
    val fgColor = when {
        !enabled -> contentColor.copy(alpha = 0.55f)
        isFocused || isHovered -> focusedContentColor
        else -> contentColor
    }
    val borderStroke = when {
        isFocused && enabled -> BorderStroke(2.dp, Color.White.copy(alpha = 0.9f))
        isHovered && enabled -> BorderStroke(1.5.dp, CinandroColors.PrimaryAmber)
        else -> null
    }

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgColor, shape)
            .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                content()
            }
        }
    }
}

@Composable
fun CinandroOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = CinandroColors.HairlineBorder,
    focusedBorderColor: Color = CinandroColors.PrimaryAmber,
    containerColor: Color = CinandroColors.Surface.copy(alpha = 0.65f),
    focusedContainerColor: Color = CinandroColors.SurfaceFocused,
    contentColor: Color = CinandroColors.TextPrimary,
    focusedContentColor: Color = CinandroColors.TextPrimary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    shape: Shape = RoundedCornerShape(50),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.04f else 1f,
        label = "cinandroOutlinedBtnScale"
    )
    val bgColor = when {
        !enabled -> containerColor.copy(alpha = 0.4f)
        isFocused || isHovered -> focusedContainerColor
        else -> containerColor
    }
    val fgColor = when {
        !enabled -> contentColor.copy(alpha = 0.45f)
        isFocused || isHovered -> focusedContentColor
        else -> contentColor
    }
    val activeBorderColor = when {
        !enabled -> borderColor.copy(alpha = 0.4f)
        isFocused -> focusedBorderColor
        isHovered -> focusedBorderColor.copy(alpha = 0.85f)
        else -> borderColor
    }
    val borderWidth = if (isFocused || isHovered) 2.dp else 1.dp

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, activeBorderColor, shape)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                content()
            }
        }
    }
}

@Composable
fun CinandroFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = CinandroColors.Surface,
    selectedContainerColor: Color = CinandroColors.PrimaryAmber,
    focusedContainerColor: Color = CinandroColors.SurfaceFocused,
    focusedSelectedContainerColor: Color = Color(0xFFFBBF24),
    contentColor: Color = CinandroColors.TextSecondary,
    selectedContentColor: Color = Color(0xFF0B0E14),
    focusedContentColor: Color = CinandroColors.TextPrimary,
    focusedSelectedContentColor: Color = Color(0xFF0B0E14),
    selectedBorderColor: Color = CinandroColors.PrimaryAmber,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    shape: Shape = RoundedCornerShape(10.dp),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) 1.04f else 1f,
        label = "cinandroChipScale"
    )
    val bgColor = when {
        selected && (isFocused || isHovered) -> focusedSelectedContainerColor
        selected -> selectedContainerColor
        isFocused || isHovered -> focusedContainerColor
        else -> containerColor
    }
    val fgColor = when {
        selected && (isFocused || isHovered) -> focusedSelectedContentColor
        selected -> selectedContentColor
        isFocused || isHovered -> focusedContentColor
        else -> contentColor
    }
    val borderColor = when {
        isFocused -> CinandroColors.PrimaryAmber
        selected -> selectedBorderColor
        isHovered -> CinandroColors.PrimaryAmber.copy(alpha = 0.8f)
        else -> CinandroColors.HairlineBorder
    }
    val borderWidth = if (isFocused || selected || isHovered) 1.5.dp else 1.dp

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, borderColor, shape)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                content()
            }
        }
    }
}

@Composable
fun CinandroCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedScale: Float = 1.05f,
    containerColor: Color = CinandroColors.Surface,
    focusedContainerColor: Color = CinandroColors.SurfaceFocused,
    contentColor: Color = CinandroColors.TextPrimary,
    focusedContentColor: Color = CinandroColors.TextPrimary,
    borderColor: Color = CinandroColors.HairlineBorder,
    focusedBorderColor: Color = CinandroColors.PrimaryAmber,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) focusedScale else 1f,
        label = "cinandroCardScale"
    )
    val bgColor = if (isFocused || isHovered) focusedContainerColor else containerColor
    val fgColor = if (isFocused || isHovered) focusedContentColor else contentColor
    val activeBorderColor = when {
        isFocused -> focusedBorderColor
        isHovered -> focusedBorderColor.copy(alpha = 0.85f)
        else -> borderColor
    }
    val borderWidth = if (isFocused || isHovered) 2.dp else 1.dp

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, activeBorderColor, shape)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        CompositionLocalProvider(LocalContentColor provides fgColor) {
            content()
        }
    }
}

private fun moveNextOrDown(focusManager: FocusManager): Boolean =
    focusManager.moveFocus(FocusDirection.Down) || focusManager.moveFocus(FocusDirection.Next)

private fun movePrevOrUp(focusManager: FocusManager): Boolean =
    focusManager.moveFocus(FocusDirection.Up) || focusManager.moveFocus(FocusDirection.Previous)

@Composable
fun TvTextInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    singleLine: Boolean = true,
    verticalPadding: Dp = 12.dp,
    imeAction: ImeAction = ImeAction.Next,
    onSubmit: (() -> Unit)? = null,
    visualTransformation: VisualTransformation = if (isPassword) {
        PasswordVisualTransformation()
    } else {
        VisualTransformation.None
    }
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CinandroColors.Background)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) CinandroColors.PrimaryAmber else CinandroColors.HairlineBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .pointerHoverIcon(PointerIcon.Text)
            .pointerInput(Unit) {
                detectTapGestures {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
            }
            .padding(horizontal = 16.dp, vertical = verticalPadding),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = CinandroColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            keyboardOptions = KeyboardOptions(
                imeAction = imeAction,
                keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                autoCorrectEnabled = !isPassword
            ),
            keyboardActions = KeyboardActions(
                onNext = { moveNextOrDown(focusManager) },
                onDone = {
                    keyboardController?.hide()
                    if (onSubmit != null) {
                        onSubmit()
                    } else {
                        moveNextOrDown(focusManager)
                    }
                },
                onGo = {
                    keyboardController?.hide()
                    if (onSubmit != null) {
                        onSubmit()
                    } else {
                        moveNextOrDown(focusManager)
                    }
                },
                onSearch = {
                    keyboardController?.hide()
                    if (onSubmit != null) {
                        onSubmit()
                    } else {
                        moveNextOrDown(focusManager)
                    }
                }
            ),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = CinandroColors.TextPrimary
            ),
            cursorBrush = SolidColor(CinandroColors.PrimaryAmber),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (keyEvent.key) {
                        Key.Tab -> {
                            if (keyEvent.isShiftPressed) {
                                movePrevOrUp(focusManager)
                            } else {
                                moveNextOrDown(focusManager)
                            }
                            true
                        }
                        Key.DirectionDown -> {
                            if (singleLine) {
                                moveNextOrDown(focusManager)
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionUp -> {
                            if (singleLine) {
                                movePrevOrUp(focusManager)
                                true
                            } else {
                                false
                            }
                        }
                        Key.Enter, Key.NumPadEnter -> {
                            if (singleLine) {
                                if (onSubmit != null) {
                                    keyboardController?.hide()
                                    onSubmit()
                                } else {
                                    moveNextOrDown(focusManager)
                                }
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }
        )
    }
}
