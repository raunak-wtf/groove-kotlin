package com.groove.music.data

import java.util.Calendar
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

@Serializable
internal data class TasteEvent(
    val session: String, val id: String = UUID.randomUUID().toString(),
    val at: Long = System.currentTimeMillis(), val hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    val song: String? = null, val previous: String? = null, val seconds: Double = 0.0,
    val duration: Double = 0.0, val starter: Boolean = false, val skip: Boolean = false,
    val query: String? = null, val artist: String? = null,
)

internal fun alternative(songs: List<Song>, index: Int, skipped: List<Song>, generated: Set<String>): Int? {
    if (skipped.size < 2 || songs.getOrNull(index+1)?.id !in generated) return null
    fun matches(s: Song) = skipped.any {
        it.primaryArtist.name.equals(s.primaryArtist.name, true) ||
            (s.genre.isNotBlank() && !s.genre.equals("YouTube",true) && it.genre.equals(s.genre,true))
    }
    if (!matches(songs[index+1])) return null
    return (index+2..songs.lastIndex).takeWhile { songs[it].id in generated }.firstOrNull { !matches(songs[it]) }
}

/** Main-thread collector. Only the HTTP call leaves the app scope. */
internal class TasteSession(private val api: GrooveApi, private val session: SessionStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pending = mutableListOf<TasteEvent>()
    private var worker: Job? = null
    private var token: String? = null
    private var previous: String? = null
    private var current: Song? = null
    private var chosen: String? = null
    private var first = true
    private var starter = false
    private var listened = 0L
    private var position = 0L
    private var duration = 0L
    private var hour = 0
    val skipped = mutableListOf<Song>()
    val generated = mutableSetOf<String>()

    private fun active(): Boolean {
        val now = session.token()
        if (token != now) {
            worker?.cancel()
            pending.clear()
            skipped.clear()
            generated.clear()
            current = null
            previous = null
            chosen = null
            first = true
            token = now
        }
        return now != null
    }

    fun search(query: String, song: Song? = null, artist: String? = null) {
        if (!active() || query.isBlank() || query.contains("://")) return
        add(TasteEvent(api.tasteId, query = query.take(160), song = song?.id, artist = artist ?: song?.primaryArtist?.id))
    }

    fun choose(id: String?) {
        if (active()) chosen = id
        generated.clear()
    }

    fun start(song: Song, pos: Long) {
        if (!active() || current?.id == song.id) return
        finish(true)
        starter = first && chosen == song.id
        first = false
        chosen = null
        current = song
        position = pos
        listened = 0
        duration = song.durationMs
        hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }

    fun progress(pos: Long, length: Long) {
        if (current == null) return
        val delta = pos - position
        if (delta in 1..2500) listened += delta
        position = pos
        if (length > 0) duration = length
    }

    fun finish(skip: Boolean) {
        if (!active()) return
        val song = current ?: return
        current = null
        if (skip && listened < 30000 && (duration <= 0 || listened < duration * .85)) {
            skipped.add(song)
            if (skipped.size > 2) skipped.removeAt(0)
        } else skipped.clear()
        add(TasteEvent(api.tasteId, hour = hour, song = song.id, previous = previous,
            seconds = listened / 1000.0, duration = duration / 1000.0, starter = starter, skip = skip))
        previous = song.id
    }

    private fun add(event: TasteEvent) {
        if (pending.size == 100) pending.removeAt(0)
        pending.add(event)
        if (worker?.isActive == true) return
        val owner = token
        worker = scope.launch {
            delay(1500)
            var wait = 2000L
            while (pending.isNotEmpty() && session.token() == owner) {
                val batch = pending.take(30)
                try {
                    if (!api.offline()) {
                        api.sendTaste(batch, requireNotNull(owner))
                        ensureActive()
                        pending.removeAll(batch.toSet())
                        wait = 2000L
                        continue
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: ApiException) {
                    if (e.status == 400) pending.removeAll(batch.toSet())
                } catch (_: Exception) { /* retry without interrupting playback */ }
                delay(wait)
                wait = (wait * 2).coerceAtMost(60000)
            }
        }
    }
}
