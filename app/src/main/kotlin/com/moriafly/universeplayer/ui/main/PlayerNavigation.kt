package com.moriafly.universeplayer.ui.main

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import com.moriafly.universeplayer.ui.screen.settings.SettingsPage
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavDisplay
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import java.io.Serializable

internal data class PlayerRoute(
    val destination: Destination,
    val collection: String? = null,
    val settingsPage: SettingsPage? = null,
) : Serializable

@Stable
internal class PlayerNavigation(
    initialRoutes: List<PlayerRoute> = listOf(PlayerRoute(Destination.LIBRARY)),
) {
    var routes by mutableStateOf(initialRoutes)
        private set
    val current: PlayerRoute get() = routes.last()

    private val listStates = mutableStateMapOf<PlayerRoute, LazyListState>()
    val activeListState: LazyListState? get() = listStates[current]

    fun selectTab(destination: Destination) {
        routes = listOf(PlayerRoute(destination))
    }

    fun openCollection(collection: String, from: PlayerRoute = current) {
        if (from != current) {
            return
        }
        val collectionRoutes = generateSequence(collection, ::parentLibraryCollection)
            .map { PlayerRoute(destination = Destination.LIBRARY, collection = it) }
            .toList()
            .asReversed()
        routes = listOf(PlayerRoute(Destination.LIBRARY)) + collectionRoutes
    }

    fun openSettings(page: SettingsPage, from: PlayerRoute = current) {
        if (from == current && from.destination == Destination.SETTINGS && from.settingsPage != page) {
            routes = routes + PlayerRoute(Destination.SETTINGS, settingsPage = page)
        }
    }

    fun back(from: PlayerRoute = current) {
        if (from == current && routes.size > 1) {
            routes = routes.dropLast(1)
        }
    }

    fun bindListState(route: PlayerRoute, listState: LazyListState) {
        listStates[route] = listState
    }

    fun unbindListState(route: PlayerRoute, listState: LazyListState) {
        if (listStates[route] === listState) {
            listStates.remove(route)
        }
    }
}

private val PlayerNavigationSaver = listSaver<PlayerNavigation, PlayerRoute>(
    save = { it.routes },
    restore = ::PlayerNavigation,
)

private val TabKeys = Destination.entries.mapTo(mutableSetOf()) { PlayerRoute(it) }

@Composable
internal fun rememberPlayerNavigation(): PlayerNavigation =
    rememberSaveable(saver = PlayerNavigationSaver) { PlayerNavigation() }

@Composable
internal fun PlayerNavigationHost(
    navigation: PlayerNavigation,
    swipeBackEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (PlayerRoute, LazyListState) -> Unit,
) {
    val motion = remember(navigation) { GlasmioNavHeaderMotion(navigation.current) }
    // Glasmio retains tab entries, so their content must observe the latest screen parameters.
    val currentContent by rememberUpdatedState(content)
    GlasmioNavDisplay(
        backStack = navigation.routes,
        motion = motion,
        modifier = modifier,
        swipeBackEnabled = swipeBackEnabled,
        retainedTabKeys = TabKeys,
        onBack = { navigation.back() },
    ) { route ->
        NavEntry(route, contentKey = route) {
            val listState = rememberLazyListState()
            DisposableEffect(navigation, route, listState) {
                navigation.bindListState(route, listState)
                onDispose { navigation.unbindListState(route, listState) }
            }
            currentContent(route, listState)
        }
    }
}
