package com.groove.music.data

import android.os.Build
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

// Cancelling a screen or changing a search query should free the network slot too.
internal suspend fun Call.readCatalogBody(): Pair<Int, String> = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWith(Result.failure(e))
        }

        override fun onResponse(call: Call, response: Response) {
            continuation.resumeWith(runCatching { response.use { it.code to it.body.string() } })
        }
    })
}

class EmailCodeRequired : IOException()

class ApiException(val status: Int, override val message: String) : IOException(message)

/** Adds bearer auth, trusted origin and session invalidation to every request. */
class GrooveInterceptor(private val sessionStore: SessionStore) : Interceptor {
    private val origin = com.groove.music.BuildConfig.GROOVE_BASE_URL.toHttpUrl()
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.url.host != origin.host || original.url.port != origin.port || original.url.scheme != origin.scheme) {
            return chain.proceed(original.newBuilder().removeHeader("Authorization").build())
        }
        val builder = original.newBuilder()
            .header("User-Agent", "Groove-Android/${com.groove.music.BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})")
            .header("Accept", "application/json")
            .header("Origin", origin.toString().trimEnd('/'))
        val token = sessionStore.token()
        if (token != null && original.header("Authorization") == null) {
            builder.header("Authorization", "Bearer $token")
        }
        val response = chain.proceed(builder.build())
        val path = original.url.encodedPath
        if (response.code == 401 && token != null && token == sessionStore.token() &&
            builder.build().header("Authorization") == "Bearer $token" &&
            !path.contains("/api/auth/sign-") && path != "/api/auth/link-social"
        ) {
            sessionStore.clear(token)
        }
        return response
    }
}

class GrooveApi(
    private val settings: SettingsStore,
    private val sessionStore: SessionStore,
    val client: OkHttpClient,
    private val json: Json,
    val offline: () -> Boolean,
) {
    private val baseUrl: String get() = settings.baseUrl.value.trimEnd('/')
    internal val audioClient by lazy { audioTransport(client) }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun audioUrl(audioFileId: String): String = "$baseUrl/api/cdn/files/$audioFileId"

    fun mediaUrl(fileId: String?): String? {
        if (fileId.isNullOrBlank()) return null
        if (fileId.startsWith("http://") || fileId.startsWith("https://")) return fileId
        return "$baseUrl/api/cdn/files/$fileId"
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        try {
            val call = client.newCall(request)
            // Release sockets when a screen leaves. Let submitted writes finish.
            val (code, body) = if (request.method == "GET") call.readCatalogBody()
                else call.execute().use { it.code to it.body.string() }
            if (code !in 200..299) throw ApiException(code, parseError(body, code))
            body
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw ApiException(0, e.message ?: "Couldn’t reach Groove. Check your connection.")
        }
    }

    private fun parseError(body: String, code: Int): String {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["error"]?.jsonPrimitive?.contentOrNull
                ?: obj["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: when (code) {
                401 -> "Sign in required"
                403 -> "You don’t have access to that"
                404 -> "Not found"
                else -> "Request failed ($code)"
            }
    }

    private fun request(path: String): Request.Builder =
        Request.Builder().url("$baseUrl$path")

    private suspend inline fun <reified T> decode(body: String): T =
        withContext(Dispatchers.Default) { json.decodeFromString<T>(body) }

    internal suspend fun signInOptions(): SignInOptions =
        decode(execute(request("/api/auth-options").build()))

    internal suspend fun requestPasswordReset(email: String) {
        val body = kotlinx.serialization.json.buildJsonObject {
            put("email", email.trim())
            put("redirectTo", "$baseUrl/reset-password")
        }
        execute(request("/api/auth/request-password-reset").post(body.toString().toRequestBody(jsonMedia)).build())
    }

    internal suspend fun googleLinked(): Boolean =
        decode<List<LinkedProvider>>(execute(request("/api/auth/list-accounts").build()))
            .any { it.providerId == "google" }

    internal suspend fun submitGoogle(idToken: String, nonce: String, link: Boolean, session: String? = null) {
        require(baseUrl == com.groove.music.BuildConfig.GROOVE_BASE_URL.trimEnd('/')) {
            "Use the official Groove server for Google sign-in."
        }
        val body = kotlinx.serialization.json.buildJsonObject {
            put("provider", "google")
            put("idToken", kotlinx.serialization.json.buildJsonObject {
                put("token", idToken)
                put("nonce", nonce)
            })
        }
        if (link) {
            execute(request("/api/auth/link-social").apply {
                if (session != null) header("Authorization", "Bearer $session")
            }.post(body.toString().toRequestBody(jsonMedia)).build())
        } else {
            try {
                authenticate("/api/auth/sign-in/social", body.toString())
            } catch (e: ApiException) {
                if (needsEmailProof(e.status, e.message)) {
                    throw GoogleVerificationRequired(PendingGoogle(idToken, nonce))
                }
                throw e
            }
            ?: throw ApiException(0, "Google didn’t return a session. Try again.")
        }
    }

    internal suspend fun signIn(email: String, password: String, code: String = "", pending: PendingGoogle? = null): Session =
        authenticate("/api/auth/sign-in/email", json.encodeToString(SignInRequest(email.trim(), password)), code, pending)
            ?: throw ApiException(0, "Sign-in didn’t return a session. Try again.")

    suspend fun signUp(name: String, email: String, password: String, code: String = ""): Session =
        authenticate("/api/auth/sign-up/email", json.encodeToString(SignUpRequest(email.trim(), password, name.trim())), code)
            ?: signIn(email, password)

    private suspend fun authenticate(path: String, body: String, code: String = "", pending: PendingGoogle? = null): Session? = withContext(Dispatchers.IO) {
        val req = request(path).apply {
            if (code.isNotEmpty()) header("X-Groove-OTP", code)
        }.post(body.toRequestBody(jsonMedia)).build()
        try {
            client.newCall(req).execute().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) {
                    if (response.code == 403 && runCatching {
                        json.parseToJsonElement(text).jsonObject["code"]?.jsonPrimitive?.content == "OTP_REQUIRED"
                    }.getOrDefault(false)) throw EmailCodeRequired()
                    val message = parseError(text, response.code)
                    throw ApiException(response.code, message)
                }
                val parsed = runCatching { decode<AuthResponse>(text) }.getOrNull()
                val token = response.header("set-auth-token")?.takeIf { it.isNotBlank() }
                    ?: parsed?.token?.takeIf { it.isNotBlank() } ?: return@withContext null
                val user = parsed?.user ?: fetchMe(token)
                if (pending != null && code.isNotEmpty()) {
                    // The authenticated server checks both identities and the matching address.
                    try {
                        submitGoogle(pending.token, pending.nonce, link = true, session = token)
                    } catch (_: ApiException) {
                        // Keep the verified email session if the Google proof expired.
                    }
                }
                sessionStore.save(token, user)
                Session(token, user)
            }
        } catch (e: EmailCodeRequired) { throw e }
        catch (e: ApiException) { throw e }
        catch (_: IOException) { throw ApiException(0, "Couldn’t reach Groove. Check your connection.") }
    }

    private suspend fun fetchMe(tokenOverride: String? = null): User {
        val builder = request("/api/me")
        if (tokenOverride != null) builder.header("Authorization", "Bearer $tokenOverride")
        val text = execute(builder.build())
        return decode<MeResponse>(text).user
    }

    suspend fun me(): User {
        val current = sessionStore.session.value ?: throw ApiException(401, "Sign in again")
        val user = fetchMe(current.token)
        sessionStore.updateUser(current, user)
        return user
    }

    suspend fun signOut() {
        val token = sessionStore.token() ?: return
        runCatching {
            withContext(Dispatchers.IO) {
                client.newCall(request("/api/auth/sign-out").header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(jsonMedia)).build()).execute().close()
            }
        }
        sessionStore.clear(token)
    }

    private suspend inline fun <reified T> catalog(path: String): T = withContext(Dispatchers.Default) {
        val call = client.newCall(request(path).build())
        call.timeout().timeout(15, TimeUnit.SECONDS)
        val (code, body) = call.readCatalogBody()
        if (code !in 200..299) throw ApiException(code, parseError(body, code))
        decode<T>(body)
    }

    suspend fun preferredGenres(genres: List<String>? = null): List<String> {
        val req = request("/api/taste/preferences")
        if (genres != null) req.post(json.encodeToString(mapOf("genres" to genres)).toRequestBody(jsonMedia))
        return decode<Map<String,List<String>>>(execute(req.build()))["genres"].orEmpty()
    }

    internal val tasteId = java.util.UUID.randomUUID().toString()
    private fun tasteParams() = "&session=$tasteId&hour=" + java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    internal suspend fun sendTaste(events: List<TasteEvent>, token: String) {
        val body = json.encodeToString(mapOf("events" to events))
        execute(request("/api/taste/events").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMedia)).build())
    }

    suspend fun home(hour: Int): HomeFeed = catalog("/api/home?hour=$hour&session=$tasteId")

    suspend fun search(query: String): SearchResponse =
        catalog("/api/search?q=${urlEncode(query.trim().take(160))}${tasteParams()}")

    suspend fun releases(): List<Release> =
        decode<ReleaseList>(execute(request("/api/releases").build())).releases

    suspend fun releaseTracks(id: String): List<Song> =
        decode<ReleaseTracks>(execute(request("/api/releases?id=${urlEncode(id)}").build())).tracks

    private suspend fun shelf(path: String): String = withContext(Dispatchers.IO) {
        val token = sessionStore.token() ?: throw ApiException(401, "Sign in required")
        val body = try {
            execute(request(path).header("Authorization", "Bearer $token").build())
        } catch (e: ApiException) {
            if (e.status != 0 || sessionStore.token() != token) throw e
            return@withContext sessionStore.shelves.read(path, token) ?: throw e
        }
        if (sessionStore.token() != token) throw ApiException(401, "Account changed")
        sessionStore.shelves.save(path, token, body)
        body
    }

    suspend fun library(): LibraryResponse =
        decode(shelf("/api/library"))

    suspend fun playlists(): List<PlaylistSummary> =
        decode<PlaylistsResponse>(shelf("/api/playlists")).playlists

    suspend fun playlist(id: String): PlaylistDetail {
        val list = decode<PlaylistResponse>(shelf("/api/playlists/$id")).playlist
        if (!list.owner) return list
        return try { list.copy(songs = shared("playlist&playlist=$id").songs) }
        catch (_: IOException) { list }
    }

    suspend fun shared(view: String): SharedCollection =
        decode(shelf("/api/mobile?view=$view"))

    suspend fun change(action: String, song: Song, playlist: String? = null) {
        val body = json.encodeToString(LibraryChange(action, song.reference(), playlist))
        execute(request("/api/mobile").post(body.toRequestBody(jsonMedia)).build())
    }

    suspend fun saveQueue(songs: List<Song>, index: Int, position: Long, active: Boolean, token: String) {
        if (index !in songs.indices || sessionStore.token() != token) return
        val start = (index - 20).coerceIn(0, (songs.size - 100).coerceAtLeast(0))
        val tracks = songs.subList(start, minOf(start + 100, songs.size)).map { it.reference() }
        val update = QueueUpdate(tracks, index - start, position.coerceIn(0L, 86400000L), active, "queue")
        execute(request("/api/mobile").header("Authorization", "Bearer $token")
            .post(json.encodeToString(update).toRequestBody(jsonMedia)).build())
    }

    suspend fun createPlaylist(name: String): PlaylistDetail {
        val body = json.encodeToString(CreatePlaylistRequest(name))
        val text = execute(
            request("/api/playlists").post(body.toRequestBody(jsonMedia)).build(),
        )
        return decode<PlaylistResponse>(text).playlist
    }

    suspend fun addToPlaylist(playlistId: String, song: Song) {
        if (song.youtubeId != null) return change("add", song, playlistId)
        val songId = song.id
        val body = json.encodeToString(AddSongRequest(songId))
        execute(request("/api/playlists/$playlistId/songs").post(body.toRequestBody(jsonMedia)).build())
    }

    suspend fun removeFromPlaylist(playlistId: String, song: Song) {
        if (song.youtubeId != null) return change("remove", song, playlistId)
        val songId = song.id
        execute(request("/api/playlists/$playlistId/songs?songId=$songId").delete().build())
    }

    suspend fun deletePlaylist(id: String) {
        execute(request("/api/playlists/$id").delete().build())
    }

    suspend fun like(song: Song, liked: Boolean) {
        if (song.youtubeId != null) return change(if (liked) "like" else "unlike", song)
        val songId = song.id
        val builder = request("/api/songs/$songId/like")
        val req = if (liked) builder.put("".toRequestBody(jsonMedia)).build()
        else builder.delete().build()
        execute(req)
    }

    suspend fun lyrics(songId: String): LyricsResponse =
        decode(execute(request("/api/songs/$songId/lyrics").build()))

    suspend fun recommendations(limit: Int = 10, exclude: List<String> = emptyList(), seed: String? = null): List<Song> {
        val params = buildString {
            append("/api/recommendations?limit=$limit").append(tasteParams())
            if (exclude.isNotEmpty()) append("&exclude=${urlEncode(exclude.joinToString(","))}")
            if (!seed.isNullOrBlank()) append("&seed=${urlEncode(seed)}")
        }
        return decode<RecommendationsResponse>(execute(request(params).build())).songs
    }

    suspend fun recordPlay(songId: String) {
        runCatching { execute(request("/api/songs/$songId/play").post("{}".toRequestBody(jsonMedia)).build()) }
    }

    suspend fun signal(songId: String, action: String) {
        val body = """{"id":"$songId","action":"$action"}"""
        runCatching { execute(request("/api/signals").post(body.toRequestBody(jsonMedia)).build()) }
    }


    internal suspend fun gameFriends(): List<GameFriend> =
        decode<GameFriends>(execute(request("/api/games/friends").build())).friends

    internal suspend fun gamePresence(slug: String?, sessionId: String) {
        val payload = json.encodeToString(mapOf("game" to slug, "session" to sessionId))
        execute(request("/api/games/friends").post(payload.toRequestBody(jsonMedia)).build())
    }

    fun chatFileUrl(fileId: String): String = "$baseUrl/api/chat/files/$fileId"

    internal suspend fun groups(id:String?):GroupState =
        decode(execute(request("/api/chat/groups" + (id?.let { "?id=$it" } ?: "")).build()))

    internal suspend fun groupAction(change:GroupChange):GroupRef =
        decode(execute(request("/api/chat/groups").post(json.encodeToString(change).toRequestBody(jsonMedia)).build()))

    internal suspend fun matchRecordings(ids:List<String>) {
        execute(request("/api/mobile/recordings").post(json.encodeToString(ids.distinct().take(10)).toRequestBody(jsonMedia)).build())
    }

    private suspend fun profileRequest(request: Request): ChatProfile? {
        val current = sessionStore.session.value ?: throw ApiException(401, "Sign in again")
        val response = decode<ChatProfileResponse>(execute(request))
        val identity = response.user
        if (identity != null && identity.id == current.user.id && sessionStore.session.value == current) {
            sessionStore.updateUser(current, current.user.copy(name = identity.name, image = identity.image))
        }
        return response.profile
    }

    suspend fun chatProfile(): ChatProfile? = profileRequest(request("/api/chat/profile").build())

    suspend fun chatAvailability(handle: String): Boolean? =
        decode<HandleAvailability>(execute(request("/api/chat/profile?check=${urlEncode(handle)}").build())).available

    suspend fun saveProfile(username: String, displayName: String, photo: ByteArray?, remove: Boolean): ChatProfile? {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("username", username.trim())
            .addFormDataPart("displayName", displayName.trim())
            .apply {
                if (photo != null) addFormDataPart("photo", "photo", photo.toRequestBody("application/octet-stream".toMediaType()))
                else if (remove) addFormDataPart("removePhoto", "true")
            }.build()
        return profileRequest(request("/api/chat/profile").post(body).build())
    }

    suspend fun chatContacts(query: String = ""): List<ChatContact> =
        decode<ChatContactsResponse>(
            execute(request("/api/chat/contacts?q=${urlEncode(query.trim())}").build()),
        ).contacts

    internal suspend fun registerPush(token: String, session: String) {
        val body = json.encodeToString(mapOf("token" to token))
        execute(request("/api/chat/device").header("Authorization", "Bearer $session")
            .post(body.toRequestBody(jsonMedia)).build())
    }

    internal suspend fun chatSocketRequest(): Request {
        val endpoint = "/api/chat/live"
        val response = execute(request(endpoint).post("{}".toRequestBody(jsonMedia)).build())
        val ticket = json.parseToJsonElement(response).jsonObject.getValue("ticket").jsonPrimitive.content
        return request(endpoint).header("X-Groove-Ticket", ticket).build()
    }

    suspend fun chatConversations(): List<ChatConversation> = withContext(Dispatchers.IO) {
        decode<ChatConversationsResponse>(execute(request("/api/chat/conversations").build())).conversations
    }

    suspend fun startChat(userId: String): String {
        val body = json.encodeToString(StartChatRequest(userId))
        return decode<ChatConversationResponse>(
            execute(request("/api/chat/conversations").post(body.toRequestBody(jsonMedia)).build()),
        ).conversation.id
    }

    suspend fun chatMessages(
        conversationId: String,
        after: String? = null,
        before: String? = null,
    ): ChatMessagesResponse = withContext(Dispatchers.IO) {
        val path = buildString {
            append("/api/chat/conversations/$conversationId/messages")
            if (before != null) append("?before=${urlEncode(before)}")
            if (!after.isNullOrBlank()) append("?after=${urlEncode(after)}")
        }
        decode<ChatMessagesResponse>(execute(request(path).header("X-Groove-Expiry", "1").build()))
    }

    suspend fun deleteChatConversation(conversationId: String) {
        execute(request("/api/chat/conversations/$conversationId").delete().build())
    }

    suspend fun sendChatMessage(
        conversationId: String,
        content: String,
        attachment: ChatAttachment? = null,
        replyToId: String? = null,
    ): ChatMessage {
        val body = json.encodeToString(SendChatMessageRequest(content.trim(), attachment, replyToId))
        return decode<ChatMessageResponse>(
            execute(request("/api/chat/conversations/$conversationId/messages")
                .post(body.toRequestBody(jsonMedia)).build()),
        ).message
    }

    internal fun markNotificationRead(thread: String, message: String, session: String) {
        val body = json.encodeToString(mapOf("through" to message))
        val call = client.newCall(request("/api/chat/conversations/$thread/read")
            .header("Authorization", "Bearer $session").post(body.toRequestBody(jsonMedia)).build())
        call.timeout().timeout(7, TimeUnit.SECONDS)
        call.execute().use { if (!it.isSuccessful) throw IOException("Could not mark as read") }
    }

    suspend fun markChatRead(conversationId: String, through: String) {
        execute(request("/api/chat/conversations/$conversationId/read")
            .post(json.encodeToString(mapOf("through" to through)).toRequestBody(jsonMedia)).build())
    }

    suspend fun sendChatTyping(conversationId: String) {
        execute(request("/api/chat/conversations/$conversationId/typing")
            .post("{}".toRequestBody(jsonMedia)).build())
    }

    suspend fun reactChatMessage(messageId: String, emoji: String): ChatReactionResponse {
        val body = json.encodeToString(ChatReactionRequest(emoji))
        return decode(execute(request("/api/chat/messages/$messageId/reactions")
            .post(body.toRequestBody(jsonMedia)).build()))
    }

    internal suspend fun scheduledMessages(thread: String): List<ChatMessage> =
        decode<ChatMarks>(execute(request("/api/chat/conversations/$thread/timed").build())).messages

    internal suspend fun cancelScheduled(thread: String, id: String) {
        execute(request("/api/chat/conversations/$thread/timed?message=$id").delete().build())
    }

    internal suspend fun sendTimed(thread: String, timed: TimedRequest) {
        execute(request("/api/chat/conversations/$thread/timed")
            .post(json.encodeToString(timed).toRequestBody(jsonMedia)).build())
    }

    internal suspend fun messageMarks(thread: String?, offset: Int): List<ChatMessage> {
        val path = "/api/chat/marks?offset=$offset" + (thread?.let { "&thread=$it" } ?: "")
        return decode<ChatMarks>(execute(request(path).build())).messages
    }

    internal suspend fun applyMessageAction(thread: String, action: MessageAction) {
        execute(request("/api/chat/conversations/$thread/actions")
            .post(json.encodeToString(action).toRequestBody(jsonMedia)).build())
    }

    suspend fun deleteChatMessage(messageId: String) {
        execute(request("/api/chat/messages/$messageId").delete().build())
    }

    private val attachmentSlot = kotlinx.coroutines.sync.Semaphore(1)

    suspend fun uploadChatAttachment(file: File, mime: String): ChatAttachment {
        attachmentSlot.acquire()
        try {
            // Let the first audio buffer fill before starting a large multipart upload.
            PlaybackPriority.yieldForAudio(6_000)
            return sendAttachment(file, mime)
        } finally {
            attachmentSlot.release()
        }
    }

    private suspend fun sendAttachment(file: File, mime: String): ChatAttachment {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", file.name, file.asRequestBody(mime.toMediaType()))
            .build()
        return decode<ChatUploadResponse>(
            execute(request("/api/chat/upload").post(body).build()),
        ).attachment
    }

    suspend fun songs(limit: Int = 100, offset: Int = 0, sort: String = "popular"): List<Song> {
        val text = execute(request("/api/songs?limit=$limit&offset=$offset&sort=$sort").build())
        return decode<SongsPage>(text).items
    }

    /* ---- Jams ---- */

    suspend fun myJams(): List<JamListItem> =
        decode<JamListResponse>(execute(request("/api/jams").build())).jams

    suspend fun createJam(name: String): JamCreated {
        val body = json.encodeToString(CreateJamRequest(name.trim()))
        return decode<JamCreatedResponse>(
            execute(request("/api/jams").post(body.toRequestBody(jsonMedia)).build()),
        ).jam
    }

    suspend fun joinJam(code: String): JamJoined {
        val body = json.encodeToString(JoinCodeRequest(code.trim().uppercase()))
        return decode<JamJoinResponse>(
            execute(request("/api/jams/join").post(body.toRequestBody(jsonMedia)).build()),
        ).jam
    }

    suspend fun jamState(id: String, msgAfter: String? = null): JamStateResponse {
        val path = if (msgAfter.isNullOrBlank()) "/api/jams/$id"
        else "/api/jams/$id?msgAfter=${urlEncode(msgAfter)}"
        return decode(execute(request(path).build()))
    }

    /**
     * Host playback control. songId is sent only when the track changes — omitting
     * the key entirely is what lets the server apply positionSec-only seeks.
     */
    suspend fun jamControl(id: String, songId: String?, isPlaying: Boolean, positionSec: Double? = null) {
        val body = kotlinx.serialization.json.buildJsonObject {
            if (songId != null) put("songId", songId)
            put("isPlaying", isPlaying)
            if (positionSec != null) put("positionSec", positionSec)
        }.toString()
        execute(request("/api/jams/$id/control").post(body.toRequestBody(jsonMedia)).build())
    }

    suspend fun addJamSong(id: String, songId: String): List<JamQueueItem> {
        val body = json.encodeToString(AddSongRequest(songId))
        return decode<JamQueueResponse>(
            execute(request("/api/jams/$id/songs").post(body.toRequestBody(jsonMedia)).build()),
        ).queue
    }

    suspend fun removeJamSong(id: String, itemId: String): List<JamQueueItem> {
        val body = json.encodeToString(RemoveJamSongRequest(itemId))
        return decode<JamQueueResponse>(
            execute(request("/api/jams/$id/songs").delete(body.toRequestBody(jsonMedia)).build()),
        ).queue
    }

    suspend fun voteJamSong(id: String, itemId: String, vote: Boolean) {
        val body = json.encodeToString(JamVoteRequest(itemId, vote))
        execute(request("/api/jams/$id/songs").patch(body.toRequestBody(jsonMedia)).build())
    }

    suspend fun sendJamMessage(id: String, content: String): JamMessage {
        val body = json.encodeToString(JamMessageRequest(content.trim().take(500)))
        return decode<JamMessageResponse>(
            execute(request("/api/jams/$id/messages").post(body.toRequestBody(jsonMedia)).build()),
        ).message
    }

    suspend fun leaveJam(id: String) {
        execute(request("/api/jams/$id/leave").post("{}".toRequestBody(jsonMedia)).build())
    }

    /* ---- Blends ---- */

    suspend fun myBlends(): List<BlendSummary> =
        decode<BlendListResponse>(execute(request("/api/blends").build())).blends

    suspend fun createBlend(name: String): BlendSummary {
        val body = json.encodeToString(CreateBlendRequest(name.trim()))
        return decode<BlendCreatedResponse>(
            execute(request("/api/blends").post(body.toRequestBody(jsonMedia)).build()),
        ).blend
    }

    suspend fun joinBlend(code: String): JamJoined {
        val body = json.encodeToString(JoinCodeRequest(code.trim().uppercase()))
        return decode<BlendJoinResponse>(
            execute(request("/api/blends/join").post(body.toRequestBody(jsonMedia)).build()),
        ).blend
    }

    suspend fun blend(id: String): BlendDetail =
        decode<BlendDetailResponse>(execute(request("/api/blends/$id").build())).blend

    suspend fun addBlendSong(id: String, songId: String) {
        val body = json.encodeToString(AddSongRequest(songId))
        execute(request("/api/blends/$id/songs").post(body.toRequestBody(jsonMedia)).build())
    }

    suspend fun removeBlendSong(id: String, songId: String) {
        execute(request("/api/blends/$id/songs?songId=${urlEncode(songId)}").delete().build())
    }

    suspend fun leaveBlend(id: String) {
        execute(request("/api/blends/$id/leave").post("{}".toRequestBody(jsonMedia)).build())
    }


    suspend fun artist(id: String): ArtistDetailResponse =
        decode(execute(request("/api/artists/$id").build()))

    suspend fun followArtist(id: String, follow: Boolean) {
        val builder = request("/api/artists/$id/follow")
        val req = if (follow) builder.put("".toRequestBody(jsonMedia)).build() else builder.delete().build()
        execute(req)
    }

    private fun urlEncode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        fun defaultClient(sessionStore: SessionStore, offline: () -> Boolean): OkHttpClient =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    if (offline()) throw IOException("Groove is offline")
                    chain.proceed(chain.request())
                }
                .addInterceptor(GrooveInterceptor(sessionStore))
                .followSslRedirects(false)
                .addNetworkInterceptor { chain ->
                    val request = chain.request()
                    if (request.url.host != "groove.raunak.wtf" || request.url.port != 443 || !request.url.isHttps) {
                        if (request.method !in setOf("GET", "HEAD")) throw IOException("Untrusted API destination")
                        return@addNetworkInterceptor chain.proceed(request.newBuilder()
                            .removeHeader("Authorization").removeHeader("X-Groove-OTP").build())
                    }
                    chain.proceed(request)
                }
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
    }
}


@kotlinx.serialization.Serializable
data class StartChatRequest(val user: String)

@kotlinx.serialization.Serializable
data class SendChatMessageRequest(
    val content: String,
    val attachment: ChatAttachment? = null,
    val replyToId: String? = null,
)

@kotlinx.serialization.Serializable
data class ChatReactionRequest(val emoji: String)
@kotlinx.serialization.Serializable
data class SongsPage(
    val items: List<Song> = emptyList(),
    val total: Int = 0,
    val nextOffset: Int? = null,
)
