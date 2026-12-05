@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.cinandro.tv.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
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
import androidx.tv.material3.NavigationDrawerItemDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.rememberDrawerState
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.ui.player.TvPlayerScreen
import com.cinandro.tv.ui.screens.AffinityScreen
import com.cinandro.tv.ui.screens.AuthScreen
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
    const val AUTH = "auth"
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
    TvNavItem(TvRoutes.CALENDAR, "calendar", "Takvim", Icons.Filled.CalendarMonth),
    TvNavItem(TvRoutes.AFFINITY, "affinity", "Künye Profilim", Icons.Filled.AutoAwesome),
    TvNavItem(TvRoutes.AUTH, "auth", "Hesabım", Icons.Filled.AccountCircle),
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

                composable(TvRoutes.AUTH) {
                    AuthScreen(
                        snapshot = currentSnapshot,
                        repository = repository,
                        onOpenSettings = {
                            navController.navigate(TvRoutes.SETTINGS)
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
                        },
                        onOpenAuth = {
                            navController.navigate(TvRoutes.AUTH)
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
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(CinandroColors.Surface)
                        .padding(horizontal = 12.dp, vertical = 20.dp)
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = if (drawerValue == DrawerValue.Open) "CINANDRO" else "CND",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.PrimaryAmber,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )

                    TV_DRAWER_ITEMS.forEach { item ->
                        val isSelected = currentRoute?.startsWith(item.matchPrefix) == true
                        NavigationDrawerItem(
                            selected = isSelected,
                            onClick = {
                                drawerState.setValue(DrawerValue.Closed)
                                navController.navigate(item.route) {
                                    popUpTo(TvRoutes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = CinandroColors.TextSecondary,
                                focusedContainerColor = CinandroColors.PrimaryAmber,
                                focusedContentColor = Color(0xFF0B0E14),
                                selectedContainerColor = CinandroColors.SurfaceFocused,
                                selectedContentColor = CinandroColors.PrimaryAmber,
                                focusedSelectedContainerColor = CinandroColors.PrimaryAmber,
                                focusedSelectedContentColor = Color(0xFF0B0E14)
                            ),
                            leadingContent = {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }
        ) {
            movableNavHost(snapshot)
        }
    }
}
