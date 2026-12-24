package com.groove.music.data

import kotlinx.serialization.Serializable

@Serializable
data class YouTubeChip(
    val title: String,
    val params: String? = null,
)

@Serializable
data class HomeArtist(
    val id: String,
    val name: String,
    val thumbnail: String? = null,
    val subtitle: String = "",
)

@Serializable
data class YouTubeHomeSection(
    val title: String,
    val songs: List<Song> = emptyList(),
)

@Serializable
data class YouTubeHomeFeed(
    val sections: List<YouTubeHomeSection> = emptyList(),
    val quickPicks: List<Song> = emptyList(),
    val artists: List<HomeArtist> = emptyList(),
    val chips: List<YouTubeChip> = emptyList(),
    val charts: List<Song> = emptyList(),
)

@Serializable
data class HomeMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val songs: List<Song> = emptyList(),
)

@Serializable
data class HomeFeedBundle(
    val groove: HomeFeed = HomeFeed(),
    val youtube: YouTubeHomeFeed = YouTubeHomeFeed(),
    val mixes: List<HomeMix> = emptyList(),
    val cachedAt: Long = 0L,
    val youtubeAt: Long = 0L,
)
