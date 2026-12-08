package com.vyrel.app

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: Int,
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val category: String = "",
    val durationSec: Int = 0,
    val fileName: String = "",
    val mediaID: String = "",
    val remoteURL: String = "",
    val isVideo: Boolean = false,
    val playCount: Int = 0,
    val addedOn: Long = System.currentTimeMillis(),
    val lyrics: String = "",
    val lyricsTried: Boolean = false
)

@Serializable
data class Account(
    val id: Int,
    val username: String,
    val fullName: String,
    val salt: String,
    val hash: String,
    val isAdmin: Boolean,
    val createdAt: Long,
    val lastLogin: Long? = null
)

@Serializable
data class FavoriteRow(val userID: Int, val trackID: Int)

@Serializable
data class Playlist(val id: Int, val userID: Int, val name: String, val trackIDs: List<Int> = emptyList())

@Serializable
data class FollowRow(val userID: Int, val artist: String)

@Serializable
data class UsageSession(val id: String, val userID: Int, val start: Long, val end: Long)

@Serializable
data class ListenItem(
    val id: Int,
    val userID: Int,
    val created: Long,
    val clipFile: String,
    val status: String = "pending",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val link: String = "",
    val message: String = ""
)

@Serializable
data class AppData(
    val tracks: List<Track> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val favorites: List<FavoriteRow> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val follows: List<FollowRow> = emptyList(),
    val sessions: List<UsageSession> = emptyList(),
    val clips: List<ListenItem> = emptyList(),
    val nextTrackID: Int = 1,
    val nextPlaylistID: Int = 1,
    val nextAccountID: Int = 1,
    val nextClipID: Int = 1
)

sealed interface LibKind {
    data object All : LibKind
    data object Fav : LibKind
    data object Top : LibKind
    data object Recent : LibKind
    data class PlaylistK(val id: Int) : LibKind
    data class ArtistK(val name: String) : LibKind
    data class GenreK(val name: String) : LibKind
}

data class NameCount(val name: String, val count: Int)
