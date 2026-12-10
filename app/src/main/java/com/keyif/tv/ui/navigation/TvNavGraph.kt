@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.navigation

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.keyif.tv.ui.components.KeyifTvPlaySymbol
import com.keyif.tv.ui.components.ProvideTvFocusReturnHost
import com.keyif.tv.ui.components.SAVED_RETURN_FOCUS_KEY
import com.keyif.tv.ui.player.TvPlayerScreen
import com.keyif.tv.ui.screens.AffinityScreen
import com.keyif.tv.ui.screens.CalendarScreen
import com.keyif.tv.ui.screens.DiscoverScreen
import com.keyif.tv.ui.screens.HomeScreen
import com.keyif.tv.ui.screens.LibraryScreen
import com.keyif.tv.ui.screens.MediaDetailScreen
import com.keyif.tv.ui.screens.PersonDetailScreen
import com.keyif.tv.ui.screens.SearchScreen
import com.keyif.tv.ui.screens.SettingsScreen
import com.keyif.tv.ui.screens.SourceSelectionScreen
import com.keyif.tv.ui.screens.WatchedScreen
import com.keyif.tv.ui.theme.KeyifTvColors

object TvRoutes {
    const val HOME = "home"
    const val DISCOVER_PATTERN = "discover?personId={personId}"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val WATCHED = "watched"
    const val CALENDAR = "calendar"
    const val AFFINITY = "affinity"
    const val SETTINGS = "settings"
    const val SETTINGS_PATTERN = "settings?tab={tab}"
    const val MEDIA_DETAIL = "media/{type}/{id}"
    const val PERSON_DETAIL = "person/{id}"
    const val SOURCE_SELECTION = "sources/{type}/{id}?season={season}&episode={episode}"
    const val PLAYER = "player/{type}/{id}?season={season}&episode={episode}&trailerKey={trailerKey}&sessionId={sessionId}&sourceIndex={sourceIndex}&autoCloudStream={autoCloudStream}"

    fun discover(personId: Int? = null): String =
        if (personId != null && personId > 0) "discover?personId=$personId" else "discover"

    fun settings(tab: String = ""): String =
        if (tab.isBlank()) SETTINGS else "settings?tab=${Uri.encode(tab)}"

    fun mediaDetail(id: Int, type: MediaType): String = "media/${type.apiValue}/$id"

    fun personDetail(id: Int): String = "person/$id"

    fun sourceSelection(
        id: Int,
        type: MediaType,
        season: Int = 0,
        episode: Int = 0
    ): String = "sources/${type.apiValue}/$id?season=$season&episode=$episode"

    fun player(
        id: Int,
        type: MediaType,
        season: Int = 0,
        episode: Int = 0,
        trailerKey: String = "",
        sessionId: String = "",
        sourceIndex: Int = 0,
        autoCloudStream: Boolean = false
    ): String {
        val encodedKey = Uri.encode(trailerKey.trim())
        val encodedSession = Uri.encode(sessionId.trim())
        return "player/${type.apiValue}/$id?season=$season&episode=$episode&trailerKey=$encodedKey&sessionId=$encodedSession&sourceIndex=$sourceIndex&autoCloudStream=$autoCloudStream"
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
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    pluginManager: CloudStreamPluginManager? = null,
    searchCoordinator: CloudStreamSearchCoordinator = remember { CloudStreamSearchCoordinator() },
    linkResolver: CloudStreamLinkResolver = remember { CloudStreamLinkResolver() },
    playbackSessionStore: PlaybackSessionStore = remember { PlaybackSessionStore() }
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isPlayerRoute = currentRoute?.startsWith("player/") == true

    var isDrawerExpanded by remember { mutableStateOf(false) }
    var suppressHoverUntilExit by remember { mutableStateOf(false) }
    var lastCollapseOrNavMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastUserKeyNavMs by remember { mutableLongStateOf(0L) }
    var hoverOpenJob by remember { mutableStateOf<Job?>(null) }

    val contentFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val drawerScope = rememberCoroutineScope()

    val moveFocusToContent: () -> Unit = {
        drawerScope.launch {
            delay(40L)
            val moved = runCatching { focusManager.moveFocus(FocusDirection.Right) }.getOrDefault(false)
            if (!moved) {
                runCatching { contentFocusRequester.requestFocus() }
            }
        }
    }

    val collapseDrawerToContent: (Boolean) -> Unit = { lockHoverUntilExit ->
        hoverOpenJob?.cancel()
        hoverOpenJob = null
        if (lockHoverUntilExit) {
            suppressHoverUntilExit = true
        }
        lastCollapseOrNavMs = System.currentTimeMillis()
        isDrawerExpanded = false
        moveFocusToContent()
    }

    if (!isPlayerRoute && isDrawerExpanded) {
        BackHandler {
            collapseDrawerToContent(true)
        }
    }

    LaunchedEffect(backStackEntry, currentRoute, isPlayerRoute) {
        hoverOpenJob?.cancel()
        hoverOpenJob = null
        lastCollapseOrNavMs = System.currentTimeMillis()
        isDrawerExpanded = false
        if (!isPlayerRoute) {
            val savedHandle = backStackEntry?.savedStateHandle
            val hasPendingReturn = savedHandle?.get<String>(SAVED_RETURN_FOCUS_KEY) != null
            if (!hasPendingReturn) {
                delay(50L)
                runCatching { contentFocusRequester.requestFocus() }
            } else {
                delay(800L)
                if (savedHandle?.get<String>(SAVED_RETURN_FOCUS_KEY) != null) {
                    savedHandle.remove<String>(SAVED_RETURN_FOCUS_KEY)
                    runCatching { contentFocusRequester.requestFocus() }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.DirectionLeft,
                        Key.Tab -> {
                            lastUserKeyNavMs = System.currentTimeMillis()
                        }
                        else -> Unit
                    }
                }
                false
            }
    ) {
        if (!isPlayerRoute) {
            val drawerScrollState = rememberScrollState()
            val isExpanded = isDrawerExpanded

            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(KeyifTvColors.Surface)
                    .onFocusChanged { focusState ->
                        if (!focusState.hasFocus) {
                            hoverOpenJob?.cancel()
                            hoverOpenJob = null
                            isDrawerExpanded = false
                        } else if (!isDrawerExpanded) {
                            val now = System.currentTimeMillis()
                            val userTriggeredByKey =
                                lastUserKeyNavMs > lastCollapseOrNavMs &&
                                    (now - lastUserKeyNavMs) <= 700L
                            if (userTriggeredByKey) {
                                isDrawerExpanded = true
                            } else {
                                // Prevent initial/default focus from auto-reopening the sidebar
                                moveFocusToContent()
                            }
                        }
                    }
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown && isDrawerExpanded) {
                            when (keyEvent.key) {
                                Key.Back, Key.Escape, Key.DirectionRight -> {
                                    collapseDrawerToContent(false)
                                    return@onPreviewKeyEvent true
                                }
                                else -> Unit
                            }
                        }
                        false
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Enter -> {
                                        if (!suppressHoverUntilExit && !isDrawerExpanded) {
                                            hoverOpenJob?.cancel()
                                            hoverOpenJob = drawerScope.launch {
                                                delay(150L)
                                                if (!suppressHoverUntilExit) {
                                                    isDrawerExpanded = true
                                                }
                                            }
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        hoverOpenJob?.cancel()
                                        hoverOpenJob = null
                                        suppressHoverUntilExit = false
                                        isDrawerExpanded = false
                                    }
                                }
                            }
                        }
                    }
                    .padding(start = 8.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // Pinned top brand header
                val toggleDrawer = {
                    hoverOpenJob?.cancel()
                    hoverOpenJob = null
                    if (isExpanded) {
                        collapseDrawerToContent(true)
                    } else {
                        suppressHoverUntilExit = false
                        isDrawerExpanded = true
                    }
                }
                val headerDescription = if (isExpanded) {
                    "Keyif TV menüsünü daralt"
                } else {
                    "Keyif TV menüsünü genişlet"
                }
                Row(
                    modifier = Modifier
                        .width(if (isExpanded) 196.dp else 48.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(onClick = toggleDrawer)
                        .semantics { contentDescription = headerDescription }
                        .testTag("drawer_brand_header")
                        .padding(horizontal = if (isExpanded) 12.dp else 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isExpanded) Arrangement.spacedBy(10.dp) else Arrangement.Center
                ) {
                    KeyifTvPlaySymbol(
                        modifier = Modifier.size(if (isExpanded) 22.dp else 20.dp),
                        innerCutoutColor = KeyifTvColors.Surface
                    )
                    if (isExpanded) {
                        Text(
                            text = "KEYİF TV",
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.PrimaryAmber
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .then(if (isExpanded) Modifier.width(196.dp) else Modifier.width(48.dp))
                        .padding(top = 4.dp, bottom = 6.dp)
                        .height(1.dp)
                        .background(KeyifTvColors.HairlineBorder)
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
                            KeyifTvDrawerItem(
                                item = item,
                                expanded = isExpanded,
                                selected = isSelected,
                                onClick = {
                                    collapseDrawerToContent(true)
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
                                        colors = listOf(KeyifTvColors.Surface, Color.Transparent)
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
                                        colors = listOf(Color.Transparent, KeyifTvColors.Surface)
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
                                .background(KeyifTvColors.HairlineBorder.copy(alpha = 0.45f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(0, thumbOffsetPx.roundToInt()) }
                                    .fillMaxWidth()
                                    .height(thumbHeightDp)
                                    .clip(RoundedCornerShape(50))
                                    .background(KeyifTvColors.PrimaryAmber.copy(alpha = 0.78f))
                            )
                        }
                    }
                }
            }
        }

        key("main_nav_host") {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(KeyifTvColors.Background)
                    .focusRequester(contentFocusRequester)
                    .focusGroup()
            ) {
                NavHost(
                    navController = navController,
                    startDestination = TvRoutes.HOME,
                    modifier = Modifier.fillMaxSize()
                ) {
                composable(TvRoutes.HOME) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        HomeScreen(
                            snapshot = snapshot,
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
                    ProvideTvFocusReturnHost(entry) {
                        val argId = entry.arguments?.getInt("personId") ?: -1
                        DiscoverScreen(
                            snapshot = snapshot,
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
                }

                composable(TvRoutes.SEARCH) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        SearchScreen(
                            snapshot = snapshot,
                            repository = repository,
                            onOpenMedia = { id, type ->
                                navController.navigate(TvRoutes.mediaDetail(id, type))
                            },
                            onOpenPerson = { id ->
                                navController.navigate(TvRoutes.personDetail(id))
                            }
                        )
                    }
                }

                composable(TvRoutes.LIBRARY) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        LibraryScreen(
                            snapshot = snapshot,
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
                }

                composable(TvRoutes.WATCHED) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        WatchedScreen(
                            snapshot = snapshot,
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
                }

                composable(TvRoutes.CALENDAR) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        CalendarScreen(
                            snapshot = snapshot,
                            repository = repository,
                            onOpenMedia = { id, type ->
                                navController.navigate(TvRoutes.mediaDetail(id, type))
                            },
                            onOpenSettings = {
                                navController.navigate(TvRoutes.SETTINGS)
                            }
                        )
                    }
                }

                composable(TvRoutes.AFFINITY) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        AffinityScreen(
                            snapshot = snapshot,
                            repository = repository,
                            onOpenPerson = { id ->
                                navController.navigate(TvRoutes.personDetail(id))
                            }
                        )
                    }
                }

                composable(
                    route = TvRoutes.SETTINGS_PATTERN,
                    arguments = listOf(
                        navArgument("tab") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        val initialTab = entry.arguments?.getString("tab").orEmpty()
                        SettingsScreen(
                            snapshot = snapshot,
                            repository = repository,
                            pluginManager = pluginManager,
                            initialTabKey = initialTab
                        )
                    }
                }

                composable(
                    route = TvRoutes.MEDIA_DETAIL,
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("id") { type = NavType.IntType }
                    )
                ) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        val mediaType = MediaType.fromRaw(entry.arguments?.getString("type"))
                        val mediaId = entry.arguments?.getInt("id") ?: 0
                        MediaDetailScreen(
                            mediaId = mediaId,
                            mediaType = mediaType,
                            snapshot = snapshot,
                            repository = repository,
                            onBack = { navController.popBackStack() },
                            onPlayMedia = { id, type, season, episode, trailerKey ->
                                if (trailerKey.isNotBlank()) {
                                    navController.navigate(
                                        TvRoutes.player(id, type, season, episode, trailerKey)
                                    )
                                } else {
                                    navController.navigate(
                                        TvRoutes.player(
                                            id = id,
                                            type = type,
                                            season = season,
                                            episode = episode,
                                            autoCloudStream = true
                                        )
                                    )
                                }
                            },
                            onOpenPerson = { id ->
                                navController.navigate(TvRoutes.personDetail(id))
                            },
                            onOpenMedia = { id, type ->
                                navController.navigate(TvRoutes.mediaDetail(id, type))
                            }
                        )
                    }
                }

                composable(
                    route = TvRoutes.SOURCE_SELECTION,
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
                        }
                    )
                ) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        val mediaType = MediaType.fromRaw(entry.arguments?.getString("type"))
                        val mediaId = entry.arguments?.getInt("id") ?: 0
                        val season = entry.arguments?.getInt("season") ?: 0
                        val episode = entry.arguments?.getInt("episode") ?: 0
                        SourceSelectionScreen(
                            mediaId = mediaId,
                            mediaType = mediaType,
                            season = season,
                            episode = episode,
                            repository = repository,
                            searchCoordinator = searchCoordinator,
                            linkResolver = linkResolver,
                            playbackSessionStore = playbackSessionStore,
                            pluginManager = pluginManager,
                            onBack = { navController.popBackStack() },
                            onManagePlugins = {
                                navController.navigate(TvRoutes.settings("PLUGINS")) {
                                    launchSingleTop = true
                                }
                            },
                            onPlayCloudStreamSession = { sessionId ->
                                navController.navigate(
                                    TvRoutes.player(
                                        id = mediaId,
                                        type = mediaType,
                                        season = season,
                                        episode = episode,
                                        sessionId = sessionId
                                    )
                                )
                            },
                            onPlayBuiltInSource = { sourceIdx ->
                                navController.navigate(
                                    TvRoutes.player(
                                        id = mediaId,
                                        type = mediaType,
                                        season = season,
                                        episode = episode,
                                        sourceIndex = sourceIdx
                                    )
                                )
                            },
                            onOpenPlaybackSettings = {
                                navController.navigate(TvRoutes.settings("PLAYBACK")) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                }

                composable(
                    route = TvRoutes.PERSON_DETAIL,
                    arguments = listOf(
                        navArgument("id") { type = NavType.IntType }
                    )
                ) { entry ->
                    ProvideTvFocusReturnHost(entry) {
                        val personId = entry.arguments?.getInt("id") ?: 0
                        PersonDetailScreen(
                            personId = personId,
                            snapshot = snapshot,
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
                        },
                        navArgument("sessionId") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("sourceIndex") {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                        navArgument("autoCloudStream") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { entry ->
                    val mediaType = MediaType.fromRaw(entry.arguments?.getString("type"))
                    val mediaId = entry.arguments?.getInt("id") ?: 0
                    val season = entry.arguments?.getInt("season") ?: 0
                    val episode = entry.arguments?.getInt("episode") ?: 0
                    val trailerKey = entry.arguments?.getString("trailerKey").orEmpty()
                    val sessionId = entry.arguments?.getString("sessionId").orEmpty()
                    val sourceIndex = entry.arguments?.getInt("sourceIndex") ?: 0
                    val autoCloudStream = entry.arguments?.getBoolean("autoCloudStream") ?: false
                    TvPlayerScreen(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        initialSeason = season,
                        initialEpisode = episode,
                        initialTrailerKey = trailerKey,
                        initialSessionId = sessionId,
                        initialSourceIndex = sourceIndex,
                        autoCloudStream = autoCloudStream,
                        playbackSessionStore = playbackSessionStore,
                        linkResolver = linkResolver,
                        pluginManager = pluginManager,
                        searchCoordinator = searchCoordinator,
                        snapshot = snapshot,
                        repository = repository,
                        onOpenManualSources = { targetSeason, targetEpisode ->
                            navController.navigate(
                                TvRoutes.sourceSelection(
                                    id = mediaId,
                                    type = mediaType,
                                    season = targetSeason,
                                    episode = targetEpisode
                                )
                            ) {
                                popUpTo(TvRoutes.PLAYER) { inclusive = true }
                            }
                        },
                        onOpenPlaybackSettings = {
                            navController.navigate(TvRoutes.settings("PLAYBACK")) {
                                launchSingleTop = true
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun KeyifTvDrawerItem(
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
        isFocused -> KeyifTvColors.PrimaryAmber
        isHovered -> KeyifTvColors.SurfaceFocused
        selected -> KeyifTvColors.SurfaceFocused
        else -> Color.Transparent
    }
    val contentColor = when {
        isFocused -> Color(0xFF0B0E14)
        selected || isHovered -> KeyifTvColors.PrimaryAmber
        else -> KeyifTvColors.TextSecondary
    }
    val borderColor = if (isHovered && !isFocused) KeyifTvColors.PrimaryAmber.copy(alpha = 0.65f) else Color.Transparent

    Row(
        modifier = Modifier
            .then(if (expanded) Modifier.width(204.dp) else Modifier)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(containerColor, shape)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand)
            .testTag("drawer_item_${item.matchPrefix}")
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
