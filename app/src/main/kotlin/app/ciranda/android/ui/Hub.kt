package app.ciranda.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ciranda.android.Channel
import app.ciranda.android.Conversation
import app.ciranda.android.Engine
import app.ciranda.android.KeyState
import app.ciranda.android.Role as UserRole
import app.ciranda.android.SavedServer
import app.ciranda.android.SessionState
import app.ciranda.android.User
import app.ciranda.android.VoiceState

/** The three places of the app; a chat opens over them. */
enum class Tab { Channels, People, Settings }

@Composable
fun BottomBar(s: SessionState, tab: Tab, onTab: (Tab) -> Unit) {
    val p = LocalPalette.current
    val mentions = s.mentioned.values.sum()
    val unread = s.unread.any { id -> s.channel(id)?.voice == false }
    Row(Modifier.fillMaxWidth().navigationBarsPadding().height(66.dp), verticalAlignment = Alignment.CenterVertically) {
        BarItem(Glyph.Hash, tr("Channels", "Canais"), tab == Tab.Channels, onClick = { onTab(Tab.Channels) }) {
            when {
                mentions > 0 -> Badge(containerColor = p.danger, contentColor = onFill(p.danger)) { Text(count(mentions)) }
                unread -> Badge(containerColor = p.accent)
            }
        }
        BarItem(Glyph.Users, tr("People", "Pessoas"), tab == Tab.People, onClick = { onTab(Tab.People) }) {
            if (s.private.unread > 0) Badge(containerColor = p.danger, contentColor = onFill(p.danger)) { Text(count(s.private.unread)) }
        }
        BarItem(Glyph.Settings, tr("Settings", "Ajustes"), tab == Tab.Settings, onClick = { onTab(Tab.Settings) })
    }
}

private fun count(n: Int) = if (n > 99) "99+" else "$n"

@Composable
private fun RowScope.BarItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit, badge: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(Radius.Card).clickable(role = Role.Tab, onClick = onClick).semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(56.dp, 32.dp).clip(Radius.Icon).background(if (selected) p.accentSoft else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            // Wider than the icon, for the badge to sit beside it.
            BadgedBox(badge = { badge() }) {
                Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (selected) p.accentText else p.muted, modifier = Modifier.size(21.dp)) }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = if (selected) p.text else p.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

/** Whether two addresses are the same server, however they were typed (as the engine compares them). */
fun sameServer(a: String, b: String): Boolean {
    fun norm(u: String) = u.trim().let { if ("://" in it) it else "http://$it" }.trimEnd('/')
    return a.isNotBlank() && norm(a).equals(norm(b), ignoreCase = true)
}

/** The voice channel someone is in, if any. */
fun SessionState.roomOf(userId: Long): Channel? =
    rosters.entries.firstOrNull { (_, r) -> r.any { it.userId == userId } }?.key?.let { channel(it) }

@Composable
fun GroupLabel(text: String) {
    Label(text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp), heading = true)
}

/** The servers signed in to, one tap from each other, and the way to invite people to this one. */
@Composable
fun ServerSheet(s: SessionState, saved: List<SavedServer>, onSwitch: (SavedServer?) -> Unit, onInvite: () -> Unit) {
    val p = LocalPalette.current
    val others = remember(saved, s.url, s.me.nickname) {
        saved.filter { it.signedIn && !(it.username == s.me.nickname && sameServer(it.url, s.url)) }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        SheetRow({ ServerTile(s.name, s.icon, 42.dp, on = true) }, s.name, "@${s.me.nickname}", onClick = null) {
            Icon(Glyph.Check, tr("On screen", "Na tela"), Modifier.size(20.dp), tint = p.accentText)
        }
        for (o in others) {
            val name = o.name.ifEmpty { o.host }
            SheetRow({ ServerTile(name, null, 42.dp, on = false) }, name, "@${o.username}", onClick = { onSwitch(o) })
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.border)
        SheetRow({ IconTile(Glyph.UserPlus, 42.dp) }, tr("Invite friends", "Convidar amigos"), null, onClick = onInvite)
        SheetRow({ IconTile(Glyph.Plus, 42.dp) }, tr("Add a server", "Adicionar servidor"), null, onClick = { onSwitch(null) })
    }
}



@Composable
private fun SheetRow(leading: @Composable () -> Unit, title: String, detail: String?, onClick: (() -> Unit)?, trailing: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Row(
        Modifier.listRow().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing()
    }
}

/** Someone's picture, with a dot when they are online: the accent while in a voice channel. */
@Composable
fun PersonAvatar(name: String, hash: String?, online: Boolean, size: Dp, dot: Dp = 14.dp, inVoice: Boolean = false, behind: Color = LocalPalette.current.surface) {
    val p = LocalPalette.current
    Box {
        Avatar(name, hash, size = size)
        if (online) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(dot).clip(CircleShape).background(behind).padding(dot / 6)
                    .clip(CircleShape).background(if (inVoice) p.accent else p.success),
            )
        }
    }
}

@Composable
fun PersonRow(u: User, online: Boolean, detail: String?, onClick: () -> Unit, inVoice: Boolean = false, trailing: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Row(
        Modifier.listRow().clickable(role = Role.Button, onClickLabel = tr("Open profile", "Abrir perfil"), onClick = onClick)
            .heightIn(min = 54.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.alpha(if (online) 1f else 0.55f)) { PersonAvatar(u.name, u.avatarHash, online, 38.dp, inVoice = inVoice) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    u.name, color = if (online) p.text else p.muted, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                RoleMark(u.role)
            }
            detail?.let { Text(it, color = p.faint, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing()
    }
}

/** The account's name, when the one shown is another. */
private fun User.handle(): String? = if (name.equals(nickname, ignoreCase = true)) null else "@$nickname"

/** From how many people on the server a search is worth its room. */
private const val SEARCH_FROM = 10

/** Everyone, each once: those you talk to in private first, then who is online, then the rest. */
@Composable
fun PeopleTab(privates: Privates, s: SessionState, list: LazyListState, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    fun matches(u: User?) = q.isEmpty() || u != null && (q in u.name.lowercase() || q in u.nickname.lowercase())
    val conversations = remember(s.private.conversations, s.users, q) { s.private.conversations.filter { matches(s.user(it.peer)) } }
    val (online, offline) = remember(s.users, s.online, s.private.conversations, q) {
        val talking = s.private.conversations.mapTo(HashSet()) { it.peer }
        s.users.values.filter { it.id != s.me.id && it.id !in talking && matches(it) }.sortedBy { it.name.lowercase() }.partition { it.id in s.online }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
        if (s.users.size > SEARCH_FROM) item(key = "search") { SearchField(query) { query = it } }
        item(key = "keys") { PrivateNotice(privates, s) }
        if (conversations.isNotEmpty()) {
            item(key = "conversations") { GroupLabel(tr("Conversations", "Conversas")) }
            items(conversations, key = { "c${it.id}" }, contentType = { "conversation" }) { c -> ConversationRow(c, s) { privates.openConversation(c.id) } }
        }
        if (online.isNotEmpty()) {
            item(key = "online") { GroupLabel(tr("Online", "Online")) }
            items(online, key = { "p${it.id}" }, contentType = { "person" }) { u ->
                val room = s.roomOf(u.id)
                PersonRow(u, true, room?.let { tr("In ${it.name}", "Em ${it.name}") } ?: u.handle(), { onProfile(u.id) }, inVoice = room != null)
            }
        }
        if (offline.isNotEmpty()) {
            item(key = "offline") { GroupLabel(tr("Offline", "Offline")) }
            items(offline, key = { "p${it.id}" }, contentType = { "person" }) { u -> PersonRow(u, false, u.handle(), { onProfile(u.id) }) }
        }
        if (q.isNotEmpty() && conversations.isEmpty() && online.isEmpty() && offline.isEmpty()) {
            item(key = "none") { Text(tr("Nobody found.", "Ninguém encontrado."), color = p.muted, modifier = Modifier.padding(20.dp)) }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val p = LocalPalette.current
    Field(
        query, onQuery, null, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
        placeholder = tr("Find someone", "Buscar pessoa"),
        leading = { Icon(Glyph.Search, null, Modifier.size(19.dp), tint = p.faint) },
        trailing = if (query.isEmpty()) null else ({ IconButton({ onQuery("") }) { Icon(Glyph.Close, tr("Clear", "Limpar"), Modifier.size(19.dp), tint = p.muted) } }),
    )
}

@Composable
private fun ConversationRow(c: Conversation, s: SessionState, onOpen: () -> Unit) {
    val u = s.user(c.peer)
    val name = u?.name ?: tr("Someone", "Alguém")
    ChatRow(
        leading = { PersonAvatar(name, u?.avatarHash, c.peer in s.online, 42.dp, inVoice = s.roomOf(c.peer) != null) },
        title = name, preview = c.preview, at = c.lastAt, bold = c.unread > 0,
        badge = { if (c.unread > 0) CountBadge(c.unread) }, onOpen = onOpen,
    )
}

/** A chat in a list, private or a channel's: its name, the last thing said, when, and what is new. */
@Composable
fun ChatRow(leading: @Composable () -> Unit, title: String, preview: String, at: Long, bold: Boolean, badge: @Composable () -> Unit, onOpen: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.listRow().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 54.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, color = if (bold) p.text else p.muted, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            )
            if (preview.isNotEmpty()) {
                Text(preview, color = if (bold) p.muted else p.faint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (at > 0) Text(remember(at) { shortTime(at) }, color = p.faint, style = MonoSmall, fontSize = 11.sp)
            badge()
        }
    }
}

/** A voice channel, before going in: who is there, and the button that joins. */
@Composable
fun RoomSheet(c: Channel, s: SessionState, onJoin: () -> Unit, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    val roster = s.rosters[c.id].orEmpty()
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyph.Volume, null, tint = if (roster.isEmpty()) p.faint else p.success)
            Spacer(Modifier.width(10.dp))
            Text(c.name, style = MaterialTheme.typography.titleLarge, color = p.text, modifier = Modifier.weight(1f).semantics { heading() })
            if (c.locked) Icon(Glyph.Lock, tr("Has a password", "Tem senha"), Modifier.size(18.dp), tint = p.faint)
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f, fill = false)) {
            if (roster.isEmpty()) item { Text(tr("Nobody here", "Ninguém na sala"), color = p.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            items(roster, key = { it.userId }) { m ->
                val u = s.user(m.userId) ?: User(m.userId, m.nickname, null, UserRole.Member, null)
                PersonRow(u, true, null, { onProfile(m.userId) }, inVoice = true) { MemberMarks(m) }
            }
        }
        Button(onJoin, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp).height(50.dp)) {
            Icon(Glyph.Headphones, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Join", "Entrar"))
        }
    }
}

/** Someone's profile: who they are, where they are, and what can be done with them. */
@Composable
fun ProfileSheet(u: User, s: SessionState, voice: State<VoiceState?>, canMessage: Boolean, onMessage: () -> Unit, onCall: (Long) -> Unit, onRoom: (Channel) -> Unit) {
    val p = LocalPalette.current
    val me = u.id == s.me.id
    val room = s.roomOf(u.id)
    val v = voice.value
    // A call needs their key, which a conversation already open with them has.
    val conversation = s.private.conversations.firstOrNull { it.peer == u.id }?.id?.takeIf { s.private.state == KeyState.Ready && u.id !in s.private.blocked }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        // Their colour across the top, with the picture over its edge, as the desktop's card has it.
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(92.dp).background(nameColor(u.name).copy(alpha = 0.55f)), contentAlignment = Alignment.TopCenter) {
                SheetHandle(Color.White.copy(alpha = 0.6f))
            }
            Box(Modifier.padding(start = 20.dp, top = 48.dp).background(p.surface, CircleShape).padding(5.dp)) {
                PersonAvatar(u.name, u.avatarHash, u.id in s.online, 84.dp, dot = 22.dp, inVoice = room != null)
            }
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    u.name, style = MaterialTheme.typography.headlineSmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )
                RoleMark(u.role, 18.dp)
            }
            Text("@${u.nickname}", color = p.muted, style = MaterialTheme.typography.bodyMedium)
            if (room != null) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(Radius.Menu).background(p.layer).border(1.dp, p.border, Radius.Menu)
                        .clickable(role = Role.Button, onClickLabel = tr("See the room", "Ver a sala")) { onRoom(room) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Glyph.Volume, null, Modifier.size(20.dp), tint = p.success)
                    Spacer(Modifier.width(10.dp))
                    Text(tr("In ${room.name}", "Em ${room.name}"), color = p.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(Glyph.ChevronRight, null, Modifier.size(18.dp), tint = p.faint)
                }
            }
            if (!me && canMessage) {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onMessage, Modifier.weight(1f).height(50.dp)) {
                        Icon(Glyph.Message, null, Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Message", "Mensagem"))
                    }
                    if (conversation != null) {
                        Button({ onCall(conversation) }, Modifier.weight(1f).height(50.dp), Kind.Standard) {
                            Icon(Glyph.Phone, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Call", "Ligar"))
                        }
                    }
                }
            }
            // In your call, a channel's or a private one: how loud you hear them.
            if (!me && v != null && ((room != null && room.id == v.channelId) || v.peer == u.id)) {
                val vol = v.volumes[u.id] ?: 1f
                var drag by remember(u.id) { mutableStateOf<Float?>(null) }
                val said = tr("Volume of ${u.name}", "Volume de ${u.name}")
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth()) {
                    Row {
                        Label(tr("Volume", "Volume"), Modifier.weight(1f))
                        Text("${((drag ?: vol) * 100).toInt()}%", color = p.muted, style = MonoSmall)
                    }
                    Slider(
                        drag ?: vol, { drag = it },
                        Modifier.semantics { contentDescription = said },
                        valueRange = 0f..3.5f, mark = 1f,
                        onValueChangeFinished = {
                            drag?.let { Engine.send("volume", "userId" to u.id, "gain" to it.toDouble()) }
                            drag = null
                        },
                    )
                }
            }
        }
    }
}
