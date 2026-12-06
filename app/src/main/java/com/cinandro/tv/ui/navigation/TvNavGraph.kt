@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.NavigationDrawer
import androidx.tv.material3.Text
import androidx.tv.material3.rememberDrawerState
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.ui.components.KeyifTvPlaySymbol
import com.cinandro.tv.ui.player.TvPlayerScreen
import com.cinandro.tv.ui.screens.AffinityScreen
import com.cinandro.tv.ui.screens.CalendarScreen
import com.cinandro.tv.ui.screens.DiscoverScreen
import com.cinandro.tv.ui.screens.HomeScreen
import com.cinandro.tv.ui.screens.LibraryScreen
import com.cinandro.tv.ui.screens.MediaDetailScreen
import com.cinandro.tv.ui.screens.PersonDetailScreen
import com.cinandro.tv.ui.screens.SearchScreen
import com.cinandro.tv.ui.screens.SettingsScreen
import com.cinandro.tv.ui.screens.WatchedScreen
import com.cinandro.tv.ui.theme.CinandroColors

object TvRoutes {
    const val HOME = "home"
    const val DISCOVER_PATTERN = "discover?personId={personId}"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val WATCHED = "watched"
    const val CALENDAR = "calendar"
    const val AFFINITY = "affinity"
    const val SETTINGS = "settings"
    const val MEDIA_DETAIL = "media/{type}/{id}"
    const val PERSON_DETAIL = "person/{id}"
    const val PLAYER = "player/{type}/{id}?season={season}&episode={episode}&trailerKey={trailerKey}"

    fun discover(personId: Int? = null): String =
        if (personId != null && personId > 0) "discover?personId=$personId" else "discover"

    fun mediaDetail(id: Int, type: MediaType): String = "media/${type.apiValue}/$id"

    fun personDetail(id: Int): String = "person/$id"

    fun player(
        id: Int,
        type: MediaType,
        season: Int = 0,
        episode: Int = 0,
        trailerKey: String = ""
    ): String {
        val encodedKey = Uri.encode(trailerKey.trim())
        return "player/${type.apiValue}/$id?season=$season&episode=$episode&trailerKey=$encodedKey"
    }
}

private data class TvNavItem(
    val route: String,
    val matchPrefix: String,
    val label: String,
    val icon: ImageVector
)

private val TV_DRAWER_ITEMS = listOf(
    TvNavItem(TvRoutes.HOME, "home", "Ana Sayfa", Icons.Filled.Home),
    TvNavItem(TvRoutes.discover(), "discover", "Keşfet", Icons.Filled.Explore),
    TvNavItem(TvRoutes.SEARCH, "search", "Ara", Icons.Filled.Search),
    TvNavItem(TvRoutes.LIBRARY, "library", "Kütüphanem", Icons.Filled.Bookmark),
    TvNavItem(TvRoutes.WATCHED, "watched", "İzlediklerim", Icons.Filled.CheckCircle),
    TvNavItem(TvRoutes.AFFINITY, "affinity", "Künye Profilim", Icons.Filled.AutoAwesome),
    TvNavItem(TvRoutes.SETTINGS, "settings", "Ayarlar", Icons.Filled.Settings)
)

@Composable
fun TvAppShell(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isPlayerRoute = currentRoute?.startsWith("player/") == true

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val movableNavHost = remember(repository) {
        movableContentOf { currentSnapshot: CinandroEngineSnapshot ->
            NavHost(
                navController = navController,
                startDestination = TvRoutes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinandroColors.Background)
            ) {
                composable(TvRoutes.HOME) {
                    HomeScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onOpenPerson = { id ->
                            navController.navigate(TvRoutes.personDetail(id))
                        },
                        onPlayMedia = { id, type, season, episode, trailerKey ->
                            navController.navigate(
                                TvRoutes.player(id, type, season, episode, trailerKey)
                            )
                        },
                        onOpenSettings = {
                            navController.navigate(TvRoutes.SETTINGS)
                        }
                    )
                }

                composable(
                    route = TvRoutes.DISCOVER_PATTERN,
                    arguments = listOf(
                        navArgument("personId") {
                            type = NavType.IntType
                            defaultValue = -1
                        }
                    )
                ) { entry ->
                    val argId = entry.arguments?.getInt("personId") ?: -1
                    DiscoverScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        initialPersonId = argId.takeIf { it > 0 },
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onOpenSettings = {
                            navController.navigate(TvRoutes.SETTINGS)
                        }
                    )
                }

                composable(TvRoutes.SEARCH) {
                    SearchScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onOpenPerson = { id ->
                            navController.navigate(TvRoutes.personDetail(id))
                        }
                    )
                }

                composable(TvRoutes.LIBRARY) {
                    LibraryScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onOpenDiscover = {
                            navController.navigate(TvRoutes.discover()) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(TvRoutes.WATCHED) {
                    WatchedScreen(
                        snapshot = currentSnapshot,
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onPlayMedia = { id, type, season, episode, trailerKey ->
                            navController.navigate(
                                TvRoutes.player(id, type, season, episode, trailerKey)
                            )
                        }
                    )
                }

                composable(TvRoutes.CALENDAR) {
                    CalendarScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onOpenSettings = {
                            navController.navigate(TvRoutes.SETTINGS)
                        }
                    )
                }

                composable(TvRoutes.AFFINITY) {
                    AffinityScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        onOpenPerson = { id ->
                            navController.navigate(TvRoutes.personDetail(id))
                        }
                    )
                }

                composable(TvRoutes.SETTINGS) {
                    SettingsScreen(
                        snapshot = currentSnapshot,
                        repository = repository
                    )
                }

                composable(
                    route = TvRoutes.MEDIA_DETAIL,
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("id") { type = NavType.IntType }
                    )
                ) { entry ->
                    val mediaType = MediaType.fromRaw(entry.arguments?.getString("type"))
                    val mediaId = entry.arguments?.getInt("id") ?: 0
                    MediaDetailScreen(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        snapshot = currentSnapshot,
                        repository = repository,
                        onBack = { navController.popBackStack() },
                        onPlayMedia = { id, type, season, episode, trailerKey ->
                            navController.navigate(
                                TvRoutes.player(id, type, season, episode, trailerKey)
                            )
                        },
                        onOpenPerson = { id ->
                            navController.navigate(TvRoutes.personDetail(id))
                        },
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        }
                    )
                }

                composable(
                    route = TvRoutes.PERSON_DETAIL,
                    arguments = listOf(
                        navArgument("id") { type = NavType.IntType }
                    )
                ) { entry ->
                    val personId = entry.arguments?.getInt("id") ?: 0
                    PersonDetailScreen(
                        personId = personId,
                        snapshot = currentSnapshot,
                        repository = repository,
                        onBack = { navController.popBackStack() },
                        onOpenMedia = { id, type ->
                            navController.navigate(TvRoutes.mediaDetail(id, type))
                        },
                        onFilterInDiscover = { pid ->
                            navController.navigate(TvRoutes.discover(pid)) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(
                    route = TvRoutes.PLAYER,
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("id") { type = NavType.IntType },
                        navArgument("season") {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                        navArgument("episode") {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                        navArgument("trailerKey") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { entry ->
                    val mediaType = MediaType.fromRaw(entry.arguments?.getString("type"))
                    val mediaId = entry.arguments?.getInt("id") ?: 0
                    val season = entry.arguments?.getInt("season") ?: 0
                    val episode = entry.arguments?.getInt("episode") ?: 0
                    val trailerKey = entry.arguments?.getString("trailerKey").orEmpty()
                    TvPlayerScreen(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        initialSeason = season,
                        initialEpisode = episode,
                        initialTrailerKey = trailerKey,
                        snapshot = currentSnapshot,
                        repository = repository,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }

    if (isPlayerRoute) {
        Box(modifier = Modifier.fillMaxSize()) {
            movableNavHost(snapshot)
        }
    } else {
        NavigationDrawer(
            drawerState = drawerState,
            drawerContent = { drawerValue ->
                val drawerScrollState = rememberScrollState()
                val drawerScope = rememberCoroutineScope()
                val isExpanded = drawerValue == DrawerValue.Open

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(CinandroColors.Surface)
                        .pointerInput(drawerState) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    when (event.type) {
                                        PointerEventType.Enter -> drawerState.setValue(DrawerValue.Open)
                                        PointerEventType.Exit -> drawerState.setValue(DrawerValue.Closed)
                                    }
                                }
                            }
                        }
                        .padding(start = 12.dp, end = 8.dp, top = 20.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    // Pinned top brand header
                    val toggleDrawer = {
                        val next = if (isExpanded) {
                            DrawerValue.Closed
                        } else {
                            DrawerValue.Open
                        }
                        drawerState.setValue(next)
                    }
                    val headerDescription = if (isExpanded) {
                        "Keyif TV menüsünü daralt"
                    } else {
                        "Keyif TV menüsünü genişlet"
                    }
                    if (isExpanded) {
                        Row(
                            modifier = Modifier
                                .width(204.dp)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = toggleDrawer)
                                .semantics { contentDescription = headerDescription }
                                .testTag("drawer_brand_header")
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KeyifTvPlaySymbol(
                                modifier = Modifier.size(24.dp),
                                innerCutoutColor = CinandroColors.Surface
                            )
                            Text(
                                text = "KEYİF TV",
                                style = MaterialTheme.typography.titleLarge,
                                color = CinandroColors.PrimaryAmber
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = toggleDrawer)
                                .semantics { contentDescription = headerDescription }
                                .testTag("drawer_brand_header"),
                            contentAlignment = Alignment.Center
                        ) {
                            KeyifTvPlaySymbol(
                                modifier = Modifier.size(22.dp),
                                innerCutoutColor = CinandroColors.Surface
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .then(if (isExpanded) Modifier.width(204.dp) else Modifier.width(48.dp))
                            .padding(top = 6.dp, bottom = 8.dp)
                            .height(1.dp)
                            .background(CinandroColors.HairlineBorder)
                    )

                    // Scrollable navigation items area with thin scrollbar & top/bottom fade cues
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .pointerInput(drawerScrollState) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.type == PointerEventType.Scroll) {
                                            val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                            if (deltaY != 0f) {
                                                drawerScope.launch {
                                                    drawerScrollState.scrollBy(deltaY * 64f)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        val density = LocalDensity.current
                        val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                        val maxScroll = drawerScrollState.maxValue

                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(drawerScrollState)
                                .padding(end = if (maxScroll > 0) 8.dp else 4.dp, bottom = 8.dp)
                                .focusRestorer()
                                .selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            TV_DRAWER_ITEMS.forEach { item ->
                                val isSelected = currentRoute?.startsWith(item.matchPrefix) == true
                                CinandroDrawerItem(
                                    item = item,
                                    expanded = isExpanded,
                                    selected = isSelected,
                                    onClick = {
                                        drawerState.setValue(DrawerValue.Closed)
                                        navController.navigate(item.route) {
                                            popUpTo(TvRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                        }

                        // Subtle top fade when scrolled down
                        val topFadeAlpha by animateFloatAsState(
                            targetValue = if (drawerScrollState.canScrollBackward) 1f else 0f,
                            label = "drawerTopFade"
                        )
                        if (topFadeAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .then(if (isExpanded) Modifier.width(204.dp) else Modifier.width(48.dp))
                                    .height(22.dp)
                                    .graphicsLayer { alpha = topFadeAlpha }
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(CinandroColors.Surface, Color.Transparent)
                                        )
                                    )
                            )
                        }

                        // Bottom fade gradient when more items exist below
                        val bottomFadeAlpha by animateFloatAsState(
                            targetValue = if (drawerScrollState.canScrollForward) 1f else 0f,
                            label = "drawerBottomFade"
                        )
                        if (bottomFadeAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .then(if (isExpanded) Modifier.width(204.dp) else Modifier.width(48.dp))
                                    .height(36.dp)
                                    .graphicsLayer { alpha = bottomFadeAlpha }
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, CinandroColors.Surface)
                                        )
                                    )
                            )
                        }

                        // Thin vertical scrollbar when menu overflows vertically
                        if (maxScroll > 0) {
                            val totalContentPx = viewportHeightPx + maxScroll.toFloat()
                            val minThumbPx = with(density) { 28.dp.toPx() }
                            val thumbHeightPx = ((viewportHeightPx / totalContentPx) * viewportHeightPx)
                                .coerceIn(minThumbPx, viewportHeightPx)
                            val scrollFraction = (drawerScrollState.value.toFloat() / maxScroll.toFloat())
                                .coerceIn(0f, 1f)
                            val thumbOffsetPx = scrollFraction * (viewportHeightPx - thumbHeightPx)
                            val thumbHeightDp = with(density) { thumbHeightPx.toDp() }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .fillMaxHeight()
                                    .width(3.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(CinandroColors.HairlineBorder.copy(alpha = 0.45f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(0, thumbOffsetPx.roundToInt()) }
                                        .fillMaxWidth()
                                        .height(thumbHeightDp)
                                        .clip(RoundedCornerShape(50))
                                        .background(CinandroColors.PrimaryAmber.copy(alpha = 0.78f))
                                )
                            }
                        }
                    }
                }
            }
        ) {
            movableNavHost(snapshot)
        }
    }
}

@Composable
private fun CinandroDrawerItem(
    item: TvNavItem,
    expanded: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(12.dp)

    val containerColor = when {
        isFocused -> CinandroColors.PrimaryAmber
        isHovered -> CinandroColors.SurfaceFocused
        selected -> CinandroColors.SurfaceFocused
        else -> Color.Transparent
    }
    val contentColor = when {
        isFocused -> Color(0xFF0B0E14)
        selected || isHovered -> CinandroColors.PrimaryAmber
        else -> CinandroColors.TextSecondary
    }
    val borderColor = if (isHovered && !isFocused) CinandroColors.PrimaryAmber.copy(alpha = 0.65f) else Color.Transparent

    Row(
        modifier = Modifier
            .then(if (expanded) Modifier.width(204.dp) else Modifier)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(containerColor, shape)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
        if (expanded) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.titleMedium,
                color = contentColor
            )
        }
    }
}
