package com.groove.music.data

import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(
    val id: String,
    val name: String,
    val avatarFileId: String? = null,
    val country: String? = null,
)

@Serializable
data class SongArtist(
    val id: String,
    val name: String,
    val avatarFileId: String? = null,
    val role: String = "featured",
)

@Serializable
data class Song(
    val id: String,
    val title: String,
    val description: String = "",
    val audioFileId: String,
    val coverFileId: String? = null,
    val durationSec: Double = 0.0,
    val genre: String = "",
    val plays: Int = 0,
    val hasLyrics: Boolean = false,
    val createdAt: String = "",
    val primaryArtist: ArtistRef,
    val artists: List<SongArtist> = emptyList(),
    val liked: Boolean = false,
) {
    val youtubeId: String? get() = id.removePrefix("yt:").takeIf { id.startsWith("yt:") && it == audioFileId }
    val durationMs: Long get() = (durationSec * 1000).toLong().coerceAtLeast(0L)
}

@Serializable
data class Artist(
    val id: String,
    val name: String,
    val bio: String = "",
    val genre: String = "",
    val country: String? = null,
    val avatarFileId: String? = null,
    val followers: Int = 0,
    val isFollowing: Boolean = false,
)

@Serializable
data class HomeFeed(
    val mood: List<Song> = emptyList(),
    val onRepeat: List<Song> = emptyList(),
    val radar: List<Song> = emptyList(),
    val radio: List<Song> = emptyList(),
    val discover: List<Song> = emptyList(),
    val trending: List<Song> = emptyList(),
    val newReleases: List<Song> = emptyList(),
    val recentPlays: List<Song> = emptyList(),
    val followingArtists: List<Artist> = emptyList(),
    val forYou: List<Song> = emptyList(),
    val discoverArtists: List<Artist> = emptyList(),
)

@Serializable
data class SearchResponse(
    val songs: List<Song> = emptyList(),
    val artists: List<Artist> = emptyList(),
)

@Serializable
data class LibraryResponse(
    val likedSongs: List<Song> = emptyList(),
    val followingArtists: List<Artist> = emptyList(),
    val blends: List<BlendSummary> = emptyList(),
    val jams: List<JamSummary> = emptyList(),
)

@Serializable
data class BlendSummary(
    val id: String,
    val name: String,
    val code: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val createdAt: String = "",
)

@Serializable
data class JamSummary(
    val id: String,
    val name: String,
    val code: String = "",
    val hostId: String = "",
    val isPlaying: Boolean = false,
    val updatedAt: String = "",
)

/* ---- Jam (live listening party) ---- */

@Serializable
data class JamListItem(
    val id: String,
    val name: String,
    val code: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val isPlaying: Boolean = false,
    val updatedAt: String = "",
)

@Serializable
data class JamListResponse(val jams: List<JamListItem> = emptyList())

@Serializable
data class JamCreated(
    val id: String,
    val name: String = "",
    val code: String = "",
    val hostId: String = "",
    val isPlaying: Boolean = false,
    val positionSec: Double = 0.0,
)

@Serializable
data class JamCreatedResponse(val jam: JamCreated)

/** The joined reference returned by /api/jams/join. */
@Serializable
data class JamJoined(
    val id: String,
    val name: String = "",
    val code: String = "",
    val hostId: String = "",
)

@Serializable
data class JamJoinResponse(val jam: JamJoined)

@Serializable
data class JamHost(
    val id: String = "",
    val name: String = "",
    val image: String? = null,
)

@Serializable
data class JamParticipant(
    val id: String,
    val name: String,
    val image: String? = null,
    val isHost: Boolean = false,
)

@Serializable
data class JamQueueItem(
    val id: String,
    val position: Int = 0,
    val votes: Int = 0,
    val voted: Boolean = false,
    val addedById: String = "",
    val addedByName: String = "",
    val addedAt: String = "",
    val song: Song,
)

/** Full jam state — the 2-second sync poll payload. Mirrors JamStateDTO on the web. */
@Serializable
data class JamState(
    val id: String,
    val name: String,
    val code: String = "",
    val hostId: String = "",
    val isPlaying: Boolean = false,
    val positionSec: Double = 0.0,
    val positionNow: Double = 0.0,
    val updatedAt: String = "",
    val serverTime: String = "",
    val currentSong: Song? = null,
    val queue: List<JamQueueItem> = emptyList(),
    val host: JamHost = JamHost(),
    val participants: List<JamParticipant> = emptyList(),
)

@Serializable
data class JamMessage(
    val id: String,
    val userId: String,
    val userName: String,
    val userImage: String? = null,
    val content: String,
    val createdAt: String = "",
)

@Serializable
data class JamStateResponse(
    val jam: JamState,
    val messages: List<JamMessage> = emptyList(),
)

@Serializable
data class JamQueueResponse(val queue: List<JamQueueItem> = emptyList())

@Serializable
data class JamMessageResponse(val message: JamMessage)

@Serializable
data class CreateJamRequest(val name: String = "")

@Serializable
data class JoinCodeRequest(val code: String)

@Serializable
data class JamVoteRequest(val itemId: String, val vote: Boolean)

@Serializable
data class JamMessageRequest(val content: String)

@Serializable
data class RemoveJamSongRequest(val itemId: String)

/* ---- Blend (shared collaborative playlist) ---- */

@Serializable
data class BlendListResponse(val blends: List<BlendSummary> = emptyList())

@Serializable
data class BlendCreatedResponse(val blend: BlendSummary)

@Serializable
data class BlendJoinResponse(val blend: JamJoined)

@Serializable
data class BlendMember(
    val id: String,
    val name: String,
    val image: String? = null,
    val isOwner: Boolean = false,
)

/** A song inside a blend, flattened server-side with the adder's name. */
@Serializable
data class BlendSong(
    val id: String,
    val title: String,
    val description: String = "",
    val audioFileId: String,
    val coverFileId: String? = null,
    val durationSec: Double = 0.0,
    val genre: String = "",
    val plays: Int = 0,
    val hasLyrics: Boolean = false,
    val createdAt: String = "",
    val primaryArtist: ArtistRef,
    val artists: List<SongArtist> = emptyList(),
    val liked: Boolean = false,
    val addedByName: String = "",
) {
    val song: Song
        get() = Song(
            id = id, title = title, description = description, audioFileId = audioFileId,
            coverFileId = coverFileId, durationSec = durationSec, genre = genre, plays = plays,
            hasLyrics = hasLyrics, createdAt = createdAt, primaryArtist = primaryArtist,
            artists = artists, liked = liked,
        )
}

@Serializable
data class BlendDetail(
    val id: String,
    val name: String,
    val code: String = "",
    val ownerId: String = "",
    val createdAt: String = "",
    val tasteMatch: Int = 0,
    val members: List<BlendMember> = emptyList(),
    val songs: List<BlendSong> = emptyList(),
)

@Serializable
data class BlendDetailResponse(val blend: BlendDetail)

@Serializable
data class CreateBlendRequest(val name: String = "")

@Serializable
data class PlaylistSummary(
    val id: String,
    val name: String,
    val coverFileId: String? = null,
    val songCount: Int = 0,
    val createdAt: String = "",
    val pinned: Boolean = false,
    val folder: String = "",
    val description: String = "",
    val visibility: String = "private",
    val owner: Boolean = true,
)

@Serializable
data class PlaylistsResponse(val playlists: List<PlaylistSummary> = emptyList())

@Serializable
data class PlaylistDetail(
    val id: String,
    val name: String,
    val description: String = "",
    val visibility: String = "private",
    val pinned: Boolean = false,
    val folder: String = "",
    val owner: Boolean = true,
    val ownerName: String = "",
    val coverFileId: String? = null,
    val createdAt: String = "",
    val songs: List<Song> = emptyList(),
)

@Serializable
data class PlaylistResponse(val playlist: PlaylistDetail)

@Serializable
data class LyricsResponse(
    val lyrics: String? = null,
    val synced: Boolean = false,
    val source: String? = null,
)

@Serializable
data class RecommendationsResponse(val songs: List<Song> = emptyList())

@Serializable
data class User(
    val id: String,
    val name: String,
    val email: String = "",
    val image: String? = null,
    val role: String = "user",
)

@Serializable
data class MeResponse(val user: User)

@Serializable
data class AuthResponse(
    val token: String? = null,
    val user: User? = null,
)

@Serializable
data class SignInRequest(val email: String, val password: String)

@Serializable
data class SignUpRequest(val email: String, val password: String, val name: String)

@Serializable
data class CreatePlaylistRequest(val name: String, val songIds: List<String> = emptyList())

@Serializable
data class AddSongRequest(val songId: String)

@Serializable
data class ArtistDetailResponse(
    val artist: Artist,
    val topSongs: List<Song> = emptyList(),
)

@Serializable
data class SavedPlayerState(
    val queue: List<Song> = emptyList(),
    val currentId: String? = null,
    val positionMs: Long = 0L,
)

@Serializable
data class DownloadedSong(
    val song: Song,
    val filePath: String,
    val sizeBytes: Long = 0L,
    val downloadedAt: Long = 0L,
    val requestedQuality: String? = null,
    val bitrate: Int? = null,
)

@Serializable
data class Release(val id: String, val title: String, val artist: String, val kind: String,
    val year: Int? = null, val tracks: List<String>, val coverFileId: String? = null)
@Serializable
data class ReleaseList(val releases: List<Release>)
@Serializable
data class ReleaseTracks(val tracks: List<Song>)

@Serializable
data class SharedCollection(val songs: List<Song> = emptyList(), val index: Int = -1, val position: Long = 0)

@Serializable
data class TrackRef(val id: String, val title: String? = null, val artist: String? = null, val duration: Int? = null)

fun Song.reference() = if (youtubeId == null) TrackRef(id) else TrackRef(
    id, title.take(300), primaryArtist.name.take(300), durationSec.toInt().coerceIn(0, 86400)
)

@Serializable
data class LibraryChange(val action: String, val track: TrackRef, val playlist: String? = null)

@Serializable
data class QueueUpdate(val tracks: List<TrackRef>, val index: Int, val position: Long, val active: Boolean, val action: String)
