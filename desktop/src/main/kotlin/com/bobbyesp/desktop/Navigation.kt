package com.bobbyesp.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

sealed interface Screen {
    data object Download : Screen
    data object Library : Screen
    data object LikedSongs : Screen
    data object Queue : Screen
    data object Settings : Screen
    data object About : Screen

    data class Album(val id: String) : Screen
    data class Playlist(val id: String) : Screen
    data class Artist(val id: String) : Screen
    data class Track(val id: String) : Screen
}

/** Pages that hide the rail and paint their own artwork backdrop edge to edge. */
val Screen.isDetailPage: Boolean
    get() = this is Screen.Album || this is Screen.Playlist || this is Screen.Artist ||
        this is Screen.Track || this is Screen.LikedSongs || this is Screen.About

class Navigator(initial: Screen = Screen.Download) {
    var stack by mutableStateOf(listOf(initial))
        private set

    val current: Screen get() = stack.last()
    val root: Screen get() = stack.first()
    val canGoBack: Boolean get() = stack.size > 1

    fun select(screen: Screen) {
        if (stack == listOf(screen)) return
        stack = listOf(screen)
    }

    fun open(screen: Screen) {
        if (screen == current) return
        stack = stack + screen
    }

    fun back(): Boolean {
        if (!canGoBack) return false
        stack = stack.dropLast(1)
        return true
    }
}
