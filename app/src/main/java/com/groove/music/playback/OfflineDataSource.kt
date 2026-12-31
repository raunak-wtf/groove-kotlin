package com.groove.music.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import com.groove.music.data.DownloadStore
import com.groove.music.data.GrooveApi
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.InputStream
import com.groove.music.data.NativeMusic
import com.groove.music.data.YouTubeQuality
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/** Resolve on every open, including seeks and songs queued before the download finished. */
@UnstableApi
internal class OfflineDataSource(
    private val downloads: DownloadStore,
    private val api: GrooveApi,
    private val connectivity: com.groove.music.data.Connectivity,
    private val selection: () -> YouTubeQuality,
) : BaseDataSource(false) {
    // Media3 reopens a progressive source at byte offsets. Keep the same encoding across seeks.
    private val quality = com.groove.music.data.StreamingTier(selection)
    private val pin = com.groove.music.data.RecordingPin()
    private val sourceChoice = DownloadChoice()
    private var local: SeekableByteChannel? = null
    private var remote: InputStream? = null
    private var uri: Uri? = null
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        val id = dataSpec.key
        val audioId = dataSpec.uri.lastPathSegment
        val stream = sourceChoice.open(dataSpec.position, api.offline()) {
            if (id != null && audioId != null) downloads.openAudio(id, audioId) else null
        }
        if (stream == null && api.offline()) throw IOException("This track isn’t downloaded")
        if (id != null) downloads.noteSource(id, stream != null)
        if (stream == null && dataSpec.uri.scheme == "groove-yt") {
            if (audioId == null || id != "yt:$audioId") throw IOException("Invalid YouTube media item")
            transferInitializing(dataSpec)
            connectivity.awaitAudioNetwork()
            val source = quality.open(dataSpec.position) { tier ->
                NativeMusic.shared.open(audioId, dataSpec.position, dataSpec.length, tier,
                    beforeRange = connectivity::awaitAudioNetwork, session = pin)
            }
            uri = dataSpec.uri
            remote = source
            transferStarted(dataSpec)
            return source.length
        }
        if (stream == null) {
            if (audioId == null || dataSpec.uri.toString() != api.audioUrl(audioId))
                throw IOException("Unknown audio source")
            transferInitializing(dataSpec)
            val url = api.audioUrl(audioId).toHttpUrl()
            val source = ResumeInput(dataSpec.position, dataSpec.length) { offset ->
                connectivity.awaitAudioNetwork()
                val target = url.newBuilder().addQueryParameter("grooveOffset", offset.toString()).build()
                val request = Request.Builder().url(target).header("Accept-Encoding", "identity").build()
                api.audioClient.newCall(request).execute()
            }
            remote = source
            uri = dataSpec.uri
            transferStarted(dataSpec)
            return source.length
        }
        try {
            transferInitializing(dataSpec)
            val available = stream.size() - dataSpec.position
            if (available < 0) throw IOException("Seek outside offline audio")
            stream.position(dataSpec.position)
            remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else minOf(available, dataSpec.length)
            uri = dataSpec.uri
            local = stream
            transferStarted(dataSpec)
            return remaining
        } catch (e: Exception) {
            stream.close()
            throw IOException("Cannot seek offline audio", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        remote?.let {
            if (api.offline()) throw IOException("Offline")
            val count = it.read(buffer, offset, length)
            if (count > 0) bytesTransferred(count)
            return count
        }
        val stream = local ?: throw IOException("Audio source closed")
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = stream.read(ByteBuffer.wrap(buffer, offset, minOf(remaining, length.toLong()).toInt()))
        if (count < 0) throw IOException("Incomplete offline audio")
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val stream = remote ?: local ?: return
        remote = null
        local = null
        uri = null
        try { stream.close() } finally { transferEnded() }
    }
}
