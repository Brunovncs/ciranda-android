package app.ciranda.android

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Where the app is, as the engine says it (`phase` in its state): the one place its words are read. */
enum class Phase {
    /** The engine has not spoken yet. */
    Loading,
    SignedOut,
    SigningIn,
    In,
    ;

    companion object {
        fun parse(s: String) = when (s) {
            "signedOut" -> SignedOut
            "signingIn" -> SigningIn
            "in" -> In
            else -> Loading
        }
    }
}

/** How the voice call stands (`state` in its voice state). */
enum class VoiceLink {
    Joining,
    Connected,
    Reconnecting,
    ;

    companion object {
        fun parse(s: String) = when (s) {
            "joining" -> Joining
            "connected" -> Connected
            else -> Reconnecting
        }
    }
}

enum class Role {
    Owner,
    Admin,
    Member,
    ;

    companion object {
        fun parse(s: String) = when (s) {
            "owner" -> Owner
            "admin" -> Admin
            else -> Member
        }
    }
}

/** A block of a message body, as `rust/src/engine/render.rs` names them (`t`). */
enum class BlockKind {
    Paragraph,
    Heading,
    Quote,
    List,
    Code,
    ;

    companion object {
        fun parse(s: String) = when (s) {
            "h" -> Heading
            "q" -> Quote
            "l" -> List
            "code" -> Code
            else -> Paragraph
        }
    }
}

@Immutable
data class User(
    val id: Long,
    val nickname: String,
    val displayName: String?,
    val role: Role,
    val avatarHash: String?,
) {
    val name: String get() = displayName?.takeIf { it.isNotBlank() } ?: nickname
    val admin: Boolean get() = role == Role.Owner || role == Role.Admin
}

@Immutable
data class Channel(
    val id: Long,
    val kind: String,
    val name: String,
    val position: Long,
    val groupId: Long?,
    val locked: Boolean,
    val micLocked: Boolean,
) {
    val voice: Boolean get() = kind == "voice"
}

@Immutable
data class Group(val id: Long, val name: String, val position: Long)

@Immutable
data class Member(
    val mid: Long,
    val userId: Long,
    val nickname: String,
    val muted: Boolean,
    val deafened: Boolean,
    val forceMuted: Boolean,
    val publishing: List<String>,
)

@Immutable
data class Emoji(val name: String, val hash: String)

@Immutable
data class SavedServer(val url: String, val host: String, val username: String, val name: String, val signedIn: Boolean)

@Immutable
data class Settings(
    val noiseSuppression: Boolean = true,
    val neural: Boolean = true,
    val echoCancellation: Boolean = true,
    val autoGain: Boolean = true,
    val voiceSounds: Boolean = true,
    val checkUpdates: Boolean = true,
    val micGain: Int = 100,
    val micSensitivity: Int = 0,
    val soundVolume: Int = 100,
    val language: String = "",
)

/** Whether this phone can take part in private conversations (`dm::KeyState`). */
enum class KeyState {
    Loading,
    Ready,
    /** The account has a key this phone doesn't: the recovery key opens it here. */
    Locked,
    Failed,
    /** The server is older than private conversations. */
    Unsupported,
    ;

    companion object {
        fun parse(s: String) = when (s) {
            "ready" -> Ready
            "locked" -> Locked
            "failed" -> Failed
            "unsupported" -> Unsupported
            else -> Loading
        }
    }
}

@Immutable
data class Conversation(val id: Long, val peer: Long, val preview: String, val previewMine: Boolean, val lastAt: Long, val unread: Int)

/** The private conversation on screen, and what stands between you and writing in it. */
@Immutable
data class OpenConversation(
    val id: Long,
    val peer: Long,
    val peerHasKey: Boolean,
    /** The other person's key changed, and the change is not accepted here. */
    val keyChanged: Boolean,
    val verified: Boolean,
    val blocked: Boolean,
    /** A message not sent because of that change. */
    val held: String?,
)

@Immutable
data class PrivateState(
    val state: KeyState = KeyState.Loading,
    val error: String? = null,
    val needsBackup: Boolean = false,
    val hasRecovery: Boolean = false,
    val conversations: List<Conversation> = emptyList(),
    val blocked: Set<Long> = emptySet(),
    val unread: Int = 0,
    val open: OpenConversation? = null,
)

/** A text channel's last message, for its row in the list. */
@Immutable
data class Latest(val author: String, val mine: Boolean, val text: String, val at: Long)

@Immutable
data class SessionState(
    val url: String,
    val name: String,
    val icon: String?,
    val up: Boolean,
    val me: User,
    val users: Map<Long, User>,
    val online: Set<Long>,
    val channels: List<Channel>,
    val groups: List<Group>,
    val rosters: Map<Long, List<Member>>,
    val unread: Set<Long>,
    val mentioned: Map<Long, Int>,
    val latest: Map<Long, Latest>,
    val openChannel: Long?,
    val maxFileBytes: Long?,
    val emojis: List<Emoji>,
    val private: PrivateState = PrivateState(),
) {
    fun user(id: Long?): User? = id?.let { users[it] }
    fun channel(id: Long?): Channel? = channels.firstOrNull { it.id == id }
}

/** A private call ringing for you, on the server on screen or one listened to in the background. */
@Immutable
data class Ring(
    val server: String,
    val username: String,
    val serverName: String,
    val conversationId: Long,
    val callerId: Long,
    val name: String,
    val avatar: String?,
    /** Answered, and on its way: its server signing in, or waking. */
    val answering: Boolean,
)

@Immutable
data class AppState(
    val phase: Phase = Phase.Loading,
    val signInError: String? = null,
    val needsServerPassword: Boolean = false,
    /** The sign-in under way was typed in the form (which stays on screen for it). */
    val signInViaForm: Boolean = false,
    /** Failed sign-ins so far, and whether the last was the account's password. */
    val signInFailures: Long = 0,
    val wrongPassword: Boolean = false,
    /** A kept sign-in found no network, and is being tried again. */
    val signInRetrying: Boolean = false,
    val formServer: String = "",
    val formNickname: String = "",
    val formRegister: Boolean = false,
    /** Filled in by an invite link: its server password, where it leads, and which invite it was. */
    val formServerPassword: String = "",
    val formInvite: String? = null,
    val formSeq: Long = 0,
    val saved: List<SavedServer> = emptyList(),
    val session: SessionState? = null,
    val ring: Ring? = null,
    val settings: Settings = Settings(),
    val version: String = "",
)

/** The call in progress: a voice channel's (`channelId`), or a private one (`conversationId`). */
@Immutable
data class VoiceState(
    val channelId: Long?,
    val conversationId: Long?,
    /** Who a private call is with. */
    val peer: Long?,
    val peerName: String?,
    val peerAvatar: String?,
    /** A private call you made, not answered yet. */
    val ringing: Boolean,
    /** When a private call was answered, in this phone's milliseconds, for its timer. */
    val since: Long?,
    val roster: List<Member>,
    /** The channel's name, or "Chamada com Ana". */
    val channel: String?,
    val state: VoiceLink,
    val muted: Boolean,
    val deafened: Boolean,
    val forceMuted: Boolean,
    val speaking: Set<Long>,
    val pingMs: Int?,
    val micFailed: Boolean,
    val volumes: Map<Long, Float>,
) {
    val private: Boolean get() = conversationId != null
}

@Immutable
data class Reaction(val emoji: String, val count: Int, val userIds: List<Long>)

@Immutable
data class Reply(val id: Long, val userId: Long?, val body: String, val attachmentName: String?)

/** A span of a message body, as `rust/src/engine/render.rs` makes them. */
@Immutable
data class Span(
    val text: String? = null,
    val code: String? = null,
    val url: String? = null,
    val custom: String? = null,
    val emojiName: String? = null,
    val mention: String? = null,
    val mentionsMe: Boolean = false,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
)

@Immutable
data class TextBlock(val kind: BlockKind, val level: Int, val ordered: Boolean, val lines: List<List<Span>>, val code: String?)

@Immutable
data class Message(
    val id: Long,
    val channelId: Long,
    val userId: Long?,
    val author: String,
    val avatar: String?,
    val body: String,
    val blocks: List<TextBlock>,
    val emojiOnly: Boolean,
    val attachmentHash: String?,
    val attachmentName: String?,
    val attachmentBytes: Long?,
    val mediaType: String?,
    val edited: Boolean,
    val reply: Reply?,
    val reactions: List<Reaction>,
    val createdAt: Long,
    val mentionsMe: Boolean,
    /** A private conversation's call, as one line. */
    val call: String? = null,
    /** It didn't open here, or was refused for not being where it was sent. */
    val unreadable: Boolean = false,
    val outOfPlace: Boolean = false,
    /** Sent with a key of theirs this phone hasn't accepted. */
    val unconfirmed: Boolean = false,
)

@Immutable
data class ChatState(
    val channelId: Long,
    val messages: List<Message>,
    val loaded: Boolean,
    val moreBefore: Boolean,
    val loadingOlder: Boolean,
    val error: String?,
    /** A private conversation's, whose id is in `channelId`. */
    val private: Boolean = false,
)

sealed interface Event {
    data class Toast(val text: String) : Event
    data class Picture(val hash: String, val path: String?) : Event
    data class NeedsPassword(val channelId: Long, val wrong: Boolean) : Event
    /** A message that calls you, from any server signed in to, for a notification. */
    data class Mention(
        val server: String,
        val username: String,
        val serverName: String,
        val channelId: Long,
        val channel: String,
        val messageId: Long,
        val author: String,
        val body: String,
    ) : Event
    data class InCall(val on: Boolean) : Event
    data class File(val path: String, val name: String) : Event
    data class Uploading(val on: Boolean) : Event
    /** A message or a file's caption that did not go: its text, back for the composer. */
    data class SendFailed(val channelId: Long, val body: String, val private: Boolean = false) : Event
    data class InviteLink(val link: String, val name: String) : Event

    /** Signed in with the form (not a kept sign-in): when the lock is offered. */
    data object SignedIn : Event
    data class PasswordChanged(val ok: Boolean, val error: String?) : Event

    /** A private message, for a notification: who sent it, never what it says. */
    data class PrivateMessage(
        val server: String,
        val username: String,
        val serverName: String,
        val conversationId: Long,
        val messageId: Long,
        val author: String,
    ) : Event

    /** The recovery key typed opened this account's key here, or didn't. */
    data class Unlocked(val ok: Boolean) : Event

    /** The recovery key, to show; null once it was put somewhere safe and forgotten here. */
    data class RecoveryKey(val key: String?) : Event

    data class SafetyNumber(val userId: Long, val number: String?, val verified: Boolean) : Event

    /** A private call that rang while away and nobody picked up, for a notification. */
    data class MissedCall(val server: String, val username: String, val serverName: String, val conversationId: Long, val author: String) : Event
}

/** The app's state as the Rust engine last said it, and its one-off events. */
object Engine {
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state

    /**
     * The language chosen in the settings, as Compose state: what `tr` reads, so every text on
     * screen is drawn again in the new language, not only the ones whose own inputs changed.
     */
    var language by mutableStateOf("")
        private set
    private val _voice = MutableStateFlow<VoiceState?>(null)
    val voice: StateFlow<VoiceState?> = _voice
    private val _chat = MutableStateFlow<ChatState?>(null)
    val chat: StateFlow<ChatState?> = _chat
    private val _privateChat = MutableStateFlow<ChatState?>(null)
    val privateChat: StateFlow<ChatState?> = _privateChat
    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<Event> = _events

    fun send(cmd: String, vararg fields: Pair<String, Any?>) {
        val o = JSONObject()
        o.put("cmd", cmd)
        for ((k, v) in fields) o.put(k, v ?: JSONObject.NULL)
        Native.command(o.toString())
    }

    fun onEvent(json: String) {
        val o = try {
            JSONObject(json)
        } catch (e: Exception) {
            return
        }
        when (o.optString("type")) {
            "state" -> {
                val next = parseState(o)
                _state.value = next
                if (language != next.settings.language) language = next.settings.language
            }
            "voice" -> _voice.value = o.optJSONObject("voice")?.let(::parseVoice)
            "chat" -> _chat.value = parseChat(o, _chat.value)
            "dmChat" -> _privateChat.value = if (o.isNull("conversationId")) null else parseChat(o, _privateChat.value, private = true)
            "privateMessage" -> _events.tryEmit(
                Event.PrivateMessage(
                    o.optString("server"), o.optString("username"), o.optString("serverName"), o.optLong("conversationId"),
                    o.optLong("messageId"), o.optString("author"),
                ),
            )
            "unlocked" -> _events.tryEmit(Event.Unlocked(o.optBoolean("ok")))
            "recoveryKey" -> _events.tryEmit(Event.RecoveryKey(o.str("key")))
            "safetyNumber" -> _events.tryEmit(Event.SafetyNumber(o.optLong("userId"), o.str("number"), o.optBoolean("verified")))
            "toast" -> _events.tryEmit(Event.Toast(o.optString("text")))
            "picture" -> _events.tryEmit(Event.Picture(o.optString("hash"), o.str("path")))
            "needsPassword" -> _events.tryEmit(Event.NeedsPassword(o.optLong("channelId"), o.optBoolean("wrong")))
            "file" -> _events.tryEmit(Event.File(o.optString("path"), o.optString("name")))
            "call" -> _events.tryEmit(Event.InCall(o.optBoolean("on")))
            "signedIn" -> _events.tryEmit(Event.SignedIn)
            "passwordChanged" -> _events.tryEmit(Event.PasswordChanged(o.optBoolean("ok"), o.str("error")))
            "inviteLink" -> _events.tryEmit(Event.InviteLink(o.optString("link"), o.optString("name")))
            "sendFailed" -> _events.tryEmit(Event.SendFailed(o.optLong("channelId"), o.optString("body"), o.optBoolean("private")))
            "uploading" -> _events.tryEmit(Event.Uploading(o.optBoolean("on")))
            "missedCall" -> _events.tryEmit(
                Event.MissedCall(o.optString("server"), o.optString("username"), o.optString("serverName"), o.optLong("conversationId"), o.optString("author")),
            )
            "mention" -> _events.tryEmit(
                Event.Mention(
                    o.optString("server"), o.optString("username"), o.optString("serverName"), o.optLong("channelId"),
                    o.optString("channel"), o.optLong("messageId"), o.optString("author"), o.optString("body"),
                ),
            )
        }
    }
}

private fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else optString(k)
private fun JSONObject.long(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)
private inline fun <T> JSONArray?.list(f: (Int) -> T): List<T> = if (this == null) emptyList() else List(length()) { f(it) }
private fun JSONArray?.longs(): List<Long> = list { this!!.optLong(it) }

private fun parseUser(o: JSONObject) = User(
    o.optLong("id"), o.optString("nickname"), o.str("displayName"), Role.parse(o.optString("role", "member")), o.str("avatarHash"),
)

private fun parseMember(o: JSONObject) = Member(
    o.optLong("mid"), o.optLong("userId"), o.optString("nickname"), o.optBoolean("muted"), o.optBoolean("deafened"),
    o.optBoolean("forceMuted") || o.optBoolean("micLocked"), o.optJSONArray("publishing").list { i -> o.optJSONArray("publishing")!!.optString(i) },
)

private fun parseState(o: JSONObject): AppState {
    val signIn = o.optJSONObject("signIn") ?: JSONObject()
    val form = signIn.optJSONObject("form") ?: JSONObject()
    val saved = signIn.optJSONArray("saved").list { i ->
        val s = signIn.optJSONArray("saved")!!.getJSONObject(i)
        SavedServer(s.optString("url"), s.optString("host"), s.optString("username"), s.optString("name"), s.optBoolean("signedIn"))
    }
    val st = o.optJSONObject("settings") ?: JSONObject()
    val settings = Settings(
        st.optBoolean("noiseSuppression", true), st.optBoolean("neural", true), st.optBoolean("echoCancellation", true),
        st.optBoolean("autoGain", true), st.optBoolean("voiceSounds", true), st.optBoolean("checkUpdates", true),
        st.optInt("micGain", 100), st.optInt("micSensitivity", 0), st.optInt("soundVolume", 100), st.optString("language"),
    )
    return AppState(
        phase = Phase.parse(o.optString("phase")),
        signInError = signIn.str("error"),
        needsServerPassword = signIn.optBoolean("serverPassword"),
        signInViaForm = signIn.optBoolean("viaForm"),
        signInFailures = signIn.optLong("failures"),
        wrongPassword = signIn.optBoolean("wrongPassword"),
        signInRetrying = signIn.optBoolean("retrying"),
        formServer = form.optString("server"),
        formNickname = form.optString("nickname"),
        formRegister = form.optBoolean("register"),
        formServerPassword = form.optString("serverPassword"),
        formInvite = form.str("invite"),
        formSeq = form.optLong("seq"),
        saved = saved,
        session = o.optJSONObject("session")?.let(::parseSession),
        ring = o.optJSONObject("ring")?.let { r ->
            Ring(
                r.optString("server"), r.optString("username"), r.optString("serverName"), r.optLong("conversationId"),
                r.optLong("callerId"), r.optString("name"), r.str("avatar"), r.optBoolean("answering"),
            )
        },
        settings = settings,
        version = o.optString("version"),
    )
}

private fun parseSession(o: JSONObject): SessionState {
    val users = o.optJSONArray("users").list { parseUser(o.optJSONArray("users")!!.getJSONObject(it)) }.associateBy { it.id }
    val channels = o.optJSONArray("channels").list { i ->
        val c = o.optJSONArray("channels")!!.getJSONObject(i)
        Channel(c.optLong("id"), c.optString("kind"), c.optString("name"), c.optLong("position"), c.long("groupId"), c.optBoolean("locked"), c.optBoolean("micLocked"))
    }
    val groups = o.optJSONArray("groups").list { i ->
        val g = o.optJSONArray("groups")!!.getJSONObject(i)
        Group(g.optLong("id"), g.optString("name"), g.optLong("position"))
    }
    val rosters = mutableMapOf<Long, List<Member>>()
    o.optJSONObject("rosters")?.let { r ->
        for (k in r.keys()) {
            val a = r.optJSONArray(k)
            rosters[k.toLong()] = a.list { parseMember(a!!.getJSONObject(it)) }
        }
    }
    val mentioned = mutableMapOf<Long, Int>()
    o.optJSONObject("mentioned")?.let { m -> for (k in m.keys()) mentioned[k.toLong()] = m.optInt(k) }
    val latest = mutableMapOf<Long, Latest>()
    o.optJSONObject("latest")?.let { l ->
        for (k in l.keys()) l.optJSONObject(k)?.let { m -> latest[k.toLong()] = Latest(m.optString("author"), m.optBoolean("mine"), m.optString("text"), m.optLong("at")) }
    }
    val emojis = o.optJSONArray("emojis").list { i ->
        val e = o.optJSONArray("emojis")!!.getJSONObject(i)
        Emoji(e.optString("name"), e.optString("hash"))
    }
    return SessionState(
        url = o.optString("url"),
        name = o.optString("name"),
        icon = o.str("icon"),
        up = o.optString("link") == "up",
        me = parseUser(o.getJSONObject("me")),
        users = users,
        online = o.optJSONArray("online").longs().toSet(),
        channels = channels,
        groups = groups,
        rosters = rosters,
        unread = o.optJSONArray("unread").longs().toSet(),
        mentioned = mentioned,
        latest = latest,
        openChannel = o.long("openChannel"),
        maxFileBytes = o.long("maxFileBytes"),
        emojis = emojis,
        private = o.optJSONObject("private")?.let(::parsePrivate) ?: PrivateState(),
    )
}

private fun parseVoice(o: JSONObject): VoiceState {
    val volumes = mutableMapOf<Long, Float>()
    o.optJSONObject("volumes")?.let { v -> for (k in v.keys()) volumes[k.toLong()] = v.optDouble(k, 1.0).toFloat() }
    val roster = o.optJSONArray("roster")
    return VoiceState(
        channelId = o.long("channelId"),
        conversationId = o.long("conversationId"),
        peer = o.long("peer"),
        peerName = o.str("peerName"),
        peerAvatar = o.str("peerAvatar"),
        ringing = o.optBoolean("ringing"),
        since = o.long("since"),
        roster = roster.list { parseMember(roster!!.getJSONObject(it)) },
        channel = o.str("channel"),
        state = VoiceLink.parse(o.optString("state")),
        muted = o.optBoolean("muted"),
        deafened = o.optBoolean("deafened"),
        forceMuted = o.optBoolean("forceMuted"),
        speaking = o.optJSONArray("speaking").longs().toSet(),
        pingMs = if (o.isNull("pingMs")) null else o.optInt("pingMs"),
        micFailed = o.optBoolean("micFailed"),
        volumes = volumes,
    )
}

private fun parseSpan(o: JSONObject) = Span(
    text = o.str("text"),
    code = o.str("code"),
    url = o.str("url"),
    custom = o.str("custom"),
    emojiName = o.str("name"),
    mention = o.str("mention"),
    mentionsMe = o.optBoolean("me"),
    bold = o.optBoolean("b"),
    italic = o.optBoolean("i"),
    strike = o.optBoolean("s"),
)

private fun parseMessage(o: JSONObject): Message {
    val rendered = o.optJSONObject("rendered") ?: JSONObject()
    val blocks = rendered.optJSONArray("blocks").list { i ->
        val b = rendered.optJSONArray("blocks")!!.getJSONObject(i)
        val lines = b.optJSONArray("lines").list { j ->
            val l = b.optJSONArray("lines")!!.getJSONArray(j)
            l.list { k -> parseSpan(l.getJSONObject(k)) }
        }
        TextBlock(BlockKind.parse(b.optString("t")), b.optInt("level"), b.optBoolean("ordered"), lines, b.str("text"))
    }
    val reactions = o.optJSONArray("reactions").list { i ->
        val r = o.optJSONArray("reactions")!!.getJSONObject(i)
        Reaction(r.optString("emoji"), r.optInt("count"), r.optJSONArray("userIds").longs())
    }
    val reply = o.optJSONObject("reply")?.let { r -> Reply(r.optLong("id"), r.long("userId"), r.optString("body"), r.str("attachmentName")) }
    return Message(
        id = o.optLong("id"),
        channelId = o.optLong("channelId"),
        userId = o.long("userId"),
        author = o.optString("author"),
        avatar = o.str("avatar"),
        body = o.optString("body"),
        blocks = blocks,
        emojiOnly = rendered.optBoolean("emojiOnly"),
        attachmentHash = o.str("attachmentHash"),
        attachmentName = o.str("attachmentName"),
        attachmentBytes = o.long("attachmentBytes"),
        mediaType = o.str("mediaType"),
        edited = !o.isNull("editedAt") && o.has("editedAt"),
        reply = reply,
        reactions = reactions,
        createdAt = o.optLong("createdAt"),
        mentionsMe = false,
        call = o.optJSONObject("private")?.str("call"),
        unreadable = o.optJSONObject("private")?.optBoolean("unreadable") == true,
        outOfPlace = o.optJSONObject("private")?.optBoolean("outOfPlace") == true,
        unconfirmed = o.optJSONObject("private")?.optBoolean("unconfirmed") == true,
    )
}

private fun parsePrivate(o: JSONObject): PrivateState {
    val list = o.optJSONArray("conversations")
    val open = o.optJSONObject("open")
    return PrivateState(
        state = KeyState.parse(o.optString("state")),
        error = o.str("error"),
        needsBackup = o.optBoolean("needsBackup"),
        hasRecovery = o.optBoolean("hasRecovery"),
        conversations = list.list { i ->
            val c = list!!.getJSONObject(i)
            Conversation(c.optLong("id"), c.optLong("peer"), c.optString("preview"), c.optBoolean("previewMine"), c.optLong("lastAt"), c.optInt("unread"))
        },
        blocked = o.optJSONArray("blocked").longs().toSet(),
        unread = o.optInt("unread"),
        open = open?.let {
            OpenConversation(
                it.optLong("id"), it.optLong("peer"), it.optBoolean("peerHasKey"), it.optBoolean("keyChanged"),
                it.optBoolean("verified"), it.optBoolean("blocked"), it.str("held"),
            )
        },
    )
}

/**
 * A message that did not change since the last time is that same object, not an equal new one:
 * the list then costs one identity check per row to be told nothing happened to it.
 */
private fun parseChat(o: JSONObject, before: ChatState?, private: Boolean = false): ChatState {
    val a = o.optJSONArray("messages")
    val channelId = if (private) o.optLong("conversationId") else o.optLong("channelId")
    val known = if (before != null && before.channelId == channelId) before.messages.associateBy { it.id } else emptyMap()
    return ChatState(
        channelId = channelId,
        messages = a.list {
            val m = parseMessage(a!!.getJSONObject(it))
            known[m.id]?.takeIf { old -> old == m } ?: m
        },
        loaded = o.optBoolean("loaded"),
        moreBefore = o.optBoolean("moreBefore"),
        loadingOlder = o.optBoolean("loadingOlder"),
        error = o.str("error"),
        private = private,
    )
}
