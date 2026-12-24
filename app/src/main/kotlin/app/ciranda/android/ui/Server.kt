package app.ciranda.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ciranda.android.AppState
import app.ciranda.android.Channel
import app.ciranda.android.Engine
import app.ciranda.android.Event
import app.ciranda.android.MainActivity
import app.ciranda.android.Member
import app.ciranda.android.Notifier
import app.ciranda.android.OpenConversation
import app.ciranda.android.SavedServer
import app.ciranda.android.SessionState
import app.ciranda.android.Updater
import app.ciranda.android.VoiceLink
import app.ciranda.android.VoiceState
import kotlinx.coroutines.launch

/** What fills the screen: the tabs, or a chat opened from them. The engine says which. */
private sealed interface Where {
    data object Home : Where
    data class InChannel(val id: Long) : Where
    data class InPrivate(val open: OpenConversation) : Where

    val key: String get() = when (this) {
        Home -> "home"
        is InChannel -> "c$id"
        is InPrivate -> "p${open.id}"
    }
}

/** What is over the screen, if anything: one sheet at a time (someone's profile aside). */
private enum class Sheet { None, Servers, Voice }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerScreen(activity: MainActivity, state: AppState, s: SessionState) {
    val p = LocalPalette.current
    // Not read here: the call changes many times a second while people talk, and what draws it
    // reads it itself, so the rest of the screen is left alone.
    val voice = Engine.voice.collectAsState()
    val inVoice by remember { derivedStateOf { voice.value != null } }
    var tab by rememberSaveable { mutableStateOf(Tab.Channels) }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var sheet by rememberSaveable { mutableStateOf(Sheet.None) }
    // Over the sheets: a voice channel looked at before joining, and someone's profile.
    var room by rememberSaveable { mutableStateOf<Long?>(null) }
    var profile by rememberSaveable { mutableStateOf<Long?>(null) }
    var askPassword by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    val privates = rememberPrivate(activity, s)
    val channelList = rememberLazyListState()
    val peopleList = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        Engine.events.collect { e ->
            if (e is Event.NeedsPassword) askPassword = e.channelId to e.wrong
        }
    }
    // The call over (left, or dropped by someone): its controls have nothing to show.
    LaunchedEffect(inVoice) { if (!inVoice && sheet == Sheet.Voice) sheet = Sheet.None }
    // A channel on screen has nothing left to tell in a notification.
    val resumed by activity.resumes.collectAsState()
    LaunchedEffect(s.url, s.me.nickname, s.openChannel, resumed) {
        s.openChannel?.let { Notifier.seen(activity, s.url, s.me.nickname, it) }
    }
    val intent by activity.pending.collectAsState()
    LaunchedEffect(intent) {
        val i = intent ?: return@LaunchedEffect
        // The engine opens the chat (`MainActivity.takeMention`); nothing may be left over it.
        if (i.action == Notifier.OPEN) {
            sheet = Sheet.None
            room = null
            profile = null
        }
        if (i.getBooleanExtra("update", false)) {
            privates.close()
            Engine.send("close")
            tab = Tab.Settings
            page = SettingsPage.Updates
        }
        activity.pending.value = null
    }

    val conversation = s.private.open
    val channel = s.channel(s.openChannel)
    val where = when {
        conversation != null -> Where.InPrivate(conversation)
        channel != null -> Where.InChannel(channel.id)
        else -> Where.Home
    }
    // From the first tab, Back sends Ciranda to the background as chat apps do, rather than
    // closing it: a call goes on either way. The sheets take Back for themselves while open.
    BackHandler {
        when {
            conversation != null -> privates.close()
            channel != null -> Engine.send("close")
            tab == Tab.Settings && page != null -> page = null
            tab != Tab.Channels -> tab = Tab.Channels
            else -> activity.moveTaskToBack(true)
        }
    }

    val openProfile = { id: Long -> profile = id }
    val showRoom = { c: Channel -> if (voice.value?.channelId == c.id) sheet = Sheet.Voice else room = c.id }
    val showCall = { if (voice.value?.private == true) activity.openCall() else sheet = Sheet.Voice }
    val switch = { target: SavedServer? ->
        sheet = Sheet.None
        activity.leavingCall {
            if (target == null) Engine.send("switch") else Engine.send("resume", "url" to target.url, "username" to target.username)
        }
    }

    // The chat on its way out is still drawn while it slides: with the latest state, not the one it left with.
    val latest = rememberUpdatedState(s)
    AnimatedContent(
        where, Modifier.fillMaxSize().background(p.bg), contentKey = { it.key },
        transitionSpec = {
            val side = if (targetState == Where.Home) -1 else 1
            (slideInHorizontally(tween(200)) { side * it / 8 } + fadeIn(tween(160))) togetherWith
                (slideOutHorizontally(tween(200)) { -side * it / 8 } + fadeOut(tween(110)))
        },
        label = "where",
    ) { at ->
        val now = latest.value
        // A chat is a pane of its own, edge to edge; the lists are one on the page.
        Column(Modifier.fillMaxSize().background(if (at == Where.Home) p.bg else p.surface)) {
            when (at) {
                Where.Home -> {
                    if (tab == Tab.Channels) ServerHeader(now) { sheet = Sheet.Servers } else TabHeader(tab, page, now.up) { page = null }
                    UpdateBanner(activity)
                    val pane = if (tab == Tab.Settings) Modifier else Modifier.padding(horizontal = 8.dp).pane()
                    Box(Modifier.weight(1f).imePadding().then(pane)) {
                        when (tab) {
                            Tab.Channels -> ChannelList(now, voice, channelList, onText = { Engine.send("open", "channelId" to it.id) }, onRoom = showRoom)
                            Tab.People -> PeopleTab(privates, now, peopleList, openProfile)
                            Tab.Settings -> SettingsTab(activity, state, now, privates, page) { page = it }
                        }
                    }
                    VoiceBarHost(voice, showCall)
                    // While typing, the keyboard has the bottom: the bar comes back when it goes.
                    if (!WindowInsets.isImeVisible) {
                        BottomBar(now, tab) { t ->
                            // The tab already on screen goes back to its beginning.
                            if (t == tab) {
                                page = null
                                scope.launch { (if (t == Tab.People) peopleList else channelList).animateScrollToItem(0) }
                            }
                            tab = t
                        }
                    }
                }
                is Where.InChannel -> now.channel(at.id)?.let { c ->
                    val place = Place(c.id, false, c.name)
                    val chat by Engine.chat.collectAsState()
                    ChannelTopBar(c, now.up) { Engine.send("close") }
                    Box(Modifier.weight(1f)) {
                        val log = chat
                        if (log != null && log.channelId == c.id) {
                            FadeIn { ChatView(activity, now, log, place, onProfile = openProfile) }
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                        }
                    }
                    VoiceBarHost(voice, showCall)
                    Composer(activity, now, place)
                }
                is Where.InPrivate -> {
                    PrivateTopBar(privates, now, at.open, onProfile = openProfile)
                    Box(Modifier.weight(1f)) { PrivateChat(activity, privates, now, at.open, onProfile = openProfile) }
                    VoiceBarHost(voice, showCall)
                    PrivateComposer(activity, privates, now, at.open)
                }
            }
        }
    }

    when (sheet) {
        Sheet.Servers -> BottomSheet({ sheet = Sheet.None }) {
            ServerSheet(s, state.saved, switch) {
                sheet = Sheet.None
                Engine.send("shareInvite")
            }
        }
        Sheet.Voice -> BottomSheet({ sheet = Sheet.None }) { VoiceSheet(voice, s, openProfile) }
        Sheet.None -> {}
    }
    room?.let { id -> s.channel(id) }?.let { c ->
        BottomSheet({ room = null }) {
            RoomSheet(
                c, s,
                onJoin = {
                    activity.join(c.id)
                    room = null
                    profile = null
                },
                onProfile = openProfile,
            )
        }
    }
    profile?.let { id -> s.user(id) }?.let { u ->
        val leaveTo = { go: () -> Unit ->
            profile = null
            room = null
            sheet = Sheet.None
            go()
        }
        BottomSheet({ profile = null }, handle = false) {
            ProfileSheet(
                u, s, voice,
                canMessage = privates.available,
                onMessage = { leaveTo { privates.openWith(u.id) } },
                onCall = { id -> leaveTo { if (voice.value?.conversationId == id) activity.openCall() else activity.call(id) } },
                onRoom = { c ->
                    profile = null
                    showRoom(c)
                },
            )
        }
    }
    askPassword?.let { (channelId, wrong) ->
        var pw by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        val join = {
            if (pw.isNotEmpty()) {
                askPassword = null
                activity.join(channelId, pw)
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
        AlertDialog(
            onDismissRequest = { askPassword = null },
            title = { Text(s.channel(channelId)?.name ?: "") },
            text = {
                Column {
                    PasswordField(
                        pw, { pw = it }, tr("Channel password", "Senha do canal"), Modifier.focusRequester(focus),
                        isError = wrong, imeAction = ImeAction.Done, keyboardActions = KeyboardActions(onDone = { join() }),
                    )
                    if (wrong) {
                        Text(
                            tr("Wrong password.", "Senha errada."), color = p.danger, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            },
            confirmButton = { Button(join, enabled = pw.isNotEmpty()) { Text(tr("Join", "Entrar")) } },
            dismissButton = { Button({ askPassword = null }, kind = Kind.Standard) { Text(tr("Cancel", "Cancelar")) } },
        )
    }
    privates.Dialogs()
}

@Composable
private fun Reconnecting() {
    val p = LocalPalette.current
    Text(
        tr("Reconnecting…", "Reconectando…"), style = MaterialTheme.typography.labelSmall, color = p.warning,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The top of the channels: which server this is, and the way to the others. */
@Composable
private fun ServerHeader(s: SessionState, onServers: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp).clip(Radius.Card)
            .clickable(role = Role.Button, onClickLabel = tr("Servers and invites", "Servidores e convites"), onClick = onServers)
            .heightIn(min = 58.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ServerTile(s.name, s.icon, 40.dp, on = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (s.up) Text("${s.online.size} online", style = MaterialTheme.typography.labelSmall, color = p.faint) else Reconnecting()
        }
        Icon(Glyph.ChevronDown, null, Modifier.size(20.dp), tint = p.muted)
    }
}

@Composable
private fun TabHeader(tab: Tab, page: SettingsPage?, up: Boolean, onBack: () -> Unit) {
    val p = LocalPalette.current
    val inside = tab == Tab.Settings && page != null
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(vertical = 4.dp).heightIn(min = 58.dp).padding(start = if (inside) 4.dp else 20.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inside) IconButton(onBack) { Icon(Glyph.ArrowLeft, tr("Back", "Voltar"), tint = p.text) }
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    tab == Tab.People -> tr("People", "Pessoas")
                    page != null -> page.title()
                    else -> tr("Settings", "Ajustes")
                },
                style = MaterialTheme.typography.titleLarge, color = p.text, modifier = Modifier.semantics { heading() },
            )
            if (!up) Reconnecting()
        }
    }
}

@Composable
private fun ChannelTopBar(c: Channel, up: Boolean, onBack: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 58.dp).bottomBorder(p.border).padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack) { Icon(Glyph.ArrowLeft, tr("Back", "Voltar"), tint = p.text) }
        Icon(if (c.locked) Glyph.Lock else Glyph.Hash, null, tint = p.muted, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (!up) Reconnecting()
        }
    }
}

@Composable
private fun UpdateBanner(activity: MainActivity) {
    val p = LocalPalette.current
    val u by Updater.state.collectAsState()
    val visible = u is Updater.State.Available || u is Updater.State.Downloading || u is Updater.State.Ready
    // Slides in, pushing the list down gently, rather than shoving it a row in one frame.
    AnimatedVisibility(visible, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val (text, action) = when (val st = u) {
            is Updater.State.Available -> tr("Version ${st.release.version} is out", "Versão ${st.release.version} disponível") to
                { Updater.download(activity, st.release) }
            is Updater.State.Downloading -> tr("Downloading ${(st.fraction * 100).toInt()}%…", "Baixando ${(st.fraction * 100).toInt()}%…") to null
            is Updater.State.Ready -> tr("Version ${st.release.version} downloaded", "Versão ${st.release.version} baixada") to
                { Updater.install(activity, st.file) }
            else -> return@AnimatedVisibility
        }
        Row(
            Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp).fillMaxWidth().clip(Radius.Control).background(p.accentSoft)
                .border(1.dp, p.accent.copy(alpha = 0.4f), Radius.Control).heightIn(min = 48.dp).padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Glyph.Download, null, Modifier.size(19.dp), tint = p.accentText)
            Spacer(Modifier.width(10.dp))
            Text(text, color = p.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (action != null) {
                TextButton(action) {
                    Text(if (u is Updater.State.Ready) tr("Install", "Instalar") else tr("Update", "Atualizar"))
                }
            }
        }
    }
}

/** The channels, in their groups, as the list will draw them: ordered once, not on every redraw. */
private class Section(val id: Long?, val name: String?, val channels: List<Channel>)

@Composable
private fun ChannelList(s: SessionState, voice: State<VoiceState?>, list: LazyListState, onText: (Channel) -> Unit, onRoom: (Channel) -> Unit) {
    val sections = remember(s.channels, s.groups) {
        val groups = s.groups.sortedBy { it.position }
        buildList {
            add(Section(null, null, s.channels.filter { c -> c.groupId == null || groups.none { g -> g.id == c.groupId } }.sortedBy { it.position }))
            for (g in groups) add(Section(g.id, g.name, s.channels.filter { it.groupId == g.id }.sortedBy { it.position }))
        }.filter { it.channels.isNotEmpty() }
    }
    if (s.channels.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 8.dp)) {
        for (section in sections) {
            if (section.name != null) {
                // By id: two groups can have the same name, and a list refuses two of one key.
                item(key = "g${section.id}", contentType = "group") { GroupLabel(section.name) }
            }
            items(section.channels, key = { it.id }, contentType = { if (it.voice) "voice" else "text" }) { c ->
                if (c.voice) VoiceChannelRow(c, s, voice, onRoom) else TextChannelRow(c, s, onText)
            }
        }
    }
}

@Composable
private fun TextChannelRow(c: Channel, s: SessionState, onText: (Channel) -> Unit) {
    val p = LocalPalette.current
    val unread = c.id in s.unread
    val mentions = s.mentioned[c.id] ?: 0
    val last = s.latest[c.id]
    ChatRow(
        leading = { Icon(if (c.locked) Glyph.Lock else Glyph.Hash, null, tint = if (unread) p.text else p.faint, modifier = Modifier.size(20.dp)) },
        title = c.name,
        preview = last?.takeIf { it.text.isNotEmpty() }?.let { if (it.mine) tr("You: ${it.text}", "Você: ${it.text}") else "${it.author}: ${it.text}" } ?: "",
        at = last?.at ?: 0,
        bold = unread,
        badge = {
            val said = tr("New messages", "Mensagens novas")
            if (mentions > 0) CountBadge(mentions, "@ ") else if (unread) Box(Modifier.size(8.dp).clip(CircleShape).background(p.accent).semantics { contentDescription = said })
        },
        onOpen = { onText(c) },
    )
}

/** How many are new, in a chat's row. */
@Composable
fun CountBadge(n: Int, before: String = "") {
    val p = LocalPalette.current
    val said = tr("$n new", if (n == 1) "1 nova" else "$n novas")
    Box(
        Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 20.dp).clip(CircleShape).background(p.accent).padding(horizontal = 7.dp)
            .clearAndSetSemantics { contentDescription = said },
        contentAlignment = Alignment.Center,
    ) { Text("$before$n", color = p.onAccent, style = MonoSmall, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
}

/** How many of those in a room show their picture in the list. */
private const val FACES = 5

@Composable
private fun VoiceChannelRow(c: Channel, s: SessionState, voice: State<VoiceState?>, onRoom: (Channel) -> Unit) {
    val p = LocalPalette.current
    val v = voice.value
    val here = v?.channelId == c.id
    val roster = s.rosters[c.id].orEmpty()
    val speakers = if (here) v.speaking else emptySet()
    Row(
        Modifier.listRow(here).clickable(role = Role.Button, onClickLabel = tr("See the room", "Ver a sala")) { onRoom(c) }
            .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Volume, tr("Voice", "Voz"), tint = if (here) p.success else p.faint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                c.name, color = if (here) p.text else p.muted, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (roster.isNotEmpty()) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        for (m in roster.take(FACES)) {
                            val u = s.user(m.userId)
                            Avatar(u?.name ?: m.nickname, u?.avatarHash, size = 26.dp, speaking = m.userId in speakers, modifier = Modifier.border(2.dp, p.surface, CircleShape))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        roster.joinToString(", ") { s.user(it.userId)?.name ?: it.nickname },
                        color = p.faint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (c.locked) Icon(Glyph.Lock, tr("Has a password", "Tem senha"), tint = p.faint, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun MemberMarks(m: Member) {
    val p = LocalPalette.current
    val tint = if (m.forceMuted) p.danger else p.faint
    if (m.deafened) {
        Icon(Glyph.HeadphonesOff, tr("Can't hear", "Não está ouvindo"), tint = tint, modifier = Modifier.size(18.dp))
    } else if (m.muted || m.forceMuted) {
        Icon(Glyph.MicOff, tr("Muted", "Microfone desligado"), tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** The call's bar, wherever you are in the app: there while a call is, sliding in and out with it. */
@Composable
private fun VoiceBarHost(voice: State<VoiceState?>, onOpen: () -> Unit) {
    val v = voice.value
    // The last call is kept for the bar to show while it slides away: by then the call is gone.
    val last = remember { arrayOfNulls<VoiceState>(1) }
    if (v != null) last[0] = v
    val shown = v ?: last[0]
    AnimatedVisibility(v != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        shown?.let { VoiceBar(it, onOpen) }
    }
}

@Composable
private fun VoiceBar(v: VoiceState, onOpen: () -> Unit) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val trouble = when {
        v.state == VoiceLink.Reconnecting -> tr("Reconnecting…", "Reconectando…")
        v.private && v.ringing -> tr("Calling…", "Chamando…")
        v.state == VoiceLink.Joining -> tr("Joining…", "Entrando…")
        v.micFailed -> tr("Microphone not connected", "Microfone sem conexão")
        else -> null
    }
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).fillMaxWidth().pane().background(p.layer)
            .clickable(role = Role.Button, onClickLabel = tr("Open the call", "Abrir a chamada"), onClick = onOpen)
            .heightIn(min = 58.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Headphones, null, tint = if (trouble == null) p.success else p.warning, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(v.channel ?: v.peerName ?: "", color = p.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trouble != null) {
                Text(trouble, color = p.warning, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (!v.private) {
                Text(people(v.roster.size), color = p.muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        IconButton({
            haptic.performHapticFeedback(if (v.muted) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            Engine.send("mute", "on" to !v.muted)
        }, fill = if (v.muted) p.tint(p.quiet) else Color.Transparent) {
            Icon(
                if (v.muted) Glyph.MicOff else Glyph.Mic,
                if (v.muted) tr("Unmute", "Ativar microfone") else tr("Mute", "Mutar"),
                tint = if (v.muted) p.quiet else p.muted,
            )
        }
        IconButton({
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            Engine.send("leave")
        }) { Icon(Glyph.HangUp, if (v.private) tr("Hang up", "Desligar") else tr("Leave", "Sair"), tint = p.danger) }
    }
}

private fun people(n: Int) = if (n == 1) tr("Just you", "Só você") else tr("$n people", "$n pessoas")

/** The voice channel you are in: who is there, and the call's controls, always in reach at the bottom. */
@Composable
private fun VoiceSheet(voice: State<VoiceState?>, s: SessionState, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    // The call may end under the sheet; its host closes the sheet a moment later.
    val v = voice.value ?: return
    val speakingLabel = tr("speaking", "falando")
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.channel ?: "", style = MaterialTheme.typography.titleLarge, color = p.text, modifier = Modifier.weight(1f).semantics { heading() })
            v.pingMs?.let { Text("$it ms", color = p.faint, style = MonoSmall) }
        }
        if (v.forceMuted) {
            Text(
                tr("You can't speak in this room.", "Você não pode falar nesta sala."),
                color = p.warning, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(v.roster, key = { it.userId }) { m ->
                val u = s.user(m.userId)
                val name = u?.name ?: m.nickname
                val speaking = m.userId in v.speaking
                Row(
                    Modifier.listRow().clickable(role = Role.Button, onClickLabel = tr("Profile and volume", "Perfil e volume")) { onProfile(m.userId) }
                        .semantics(mergeDescendants = true) { if (speaking) stateDescription = speakingLabel }
                        .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(name, u?.avatarHash, size = 42.dp, speaking = speaking)
                    Spacer(Modifier.width(14.dp))
                    Text(name, color = p.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    MemberMarks(m)
                    if (m.userId != s.me.id) {
                        Spacer(Modifier.width(12.dp))
                        Icon(Glyph.Volume, null, tint = p.faint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("${((v.volumes[m.userId] ?: 1f) * 100).toInt()}%", color = p.muted, style = MonoSmall)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            CallButton(
                if (v.muted) Glyph.MicOff else Glyph.Mic,
                if (v.muted) tr("Unmute", "Ativar microfone") else tr("Mute", "Mutar"),
                if (v.muted) CallLook.Off else CallLook.Plain,
            ) {
                haptic.performHapticFeedback(if (v.muted) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                Engine.send("mute", "on" to !v.muted)
            }
            CallButton(
                if (v.deafened) Glyph.HeadphonesOff else Glyph.Headphones,
                if (v.deafened) tr("Undeafen", "Voltar a ouvir") else tr("Deafen", "Ensurdecer"),
                if (v.deafened) CallLook.Off else CallLook.Plain,
            ) {
                haptic.performHapticFeedback(if (v.deafened) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                Engine.send("deafen", "on" to !v.deafened)
            }
            CallButton(Glyph.HangUp, tr("Leave", "Sair"), CallLook.End) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                Engine.send("leave")
            }
        }
    }
}
