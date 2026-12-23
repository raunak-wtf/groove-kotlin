package com.groove.music.data

internal enum class MusicRoom { Jam, Blend }

// Plain text stays readable on older clients and can use the normal private DM envelope.
internal data class MusicInvite(val room: MusicRoom, val code: String, val name: String) {
    fun message(): String {
        val title = name.replace(Regex("[\\p{Cc}\\p{Zl}\\p{Zp}]"), " ").trim().take(80).ifBlank { room.name }
        return "Groove $room · $code\n$title"
    }

    companion object {
        private val format = Regex("Groove (Jam|Blend) · ([A-HJ-NP-Z2-9]{6})\\n([^\\p{Cc}\\p{Zl}\\p{Zp}]{1,80})")
        fun parse(body: String): MusicInvite? {
            if (!body.startsWith("Groove ") || body.length > 185) return null
            val (room, code, name) = format.matchEntire(body)?.destructured ?: return null
            if (name.isBlank()) return null
            return MusicInvite(MusicRoom.valueOf(room), code, name)
        }
    }
}

internal data class ShareRoom(val id: String, val invite: MusicInvite)

internal suspend fun GrooveApi.createShareRoom(room: MusicRoom, name: String): ShareRoom =
    when (room) {
        MusicRoom.Jam -> createJam(name).let { ShareRoom(it.id, MusicInvite(room, it.code, it.name)) }
        MusicRoom.Blend -> createBlend(name).let { ShareRoom(it.id, MusicInvite(room, it.code, it.name)) }
    }

internal suspend fun GrooveApi.shareRooms(room: MusicRoom): List<ShareRoom> =
    when (room) {
        MusicRoom.Jam -> myJams().map { ShareRoom(it.id, MusicInvite(room, it.code, it.name)) }
        MusicRoom.Blend -> myBlends().map { ShareRoom(it.id, MusicInvite(room, it.code, it.name)) }
    }

internal fun isCatalogueTrack(id: String) =
    Regex("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}").matches(id)
