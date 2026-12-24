package app.ciranda.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.ciranda.android.BlockKind
import app.ciranda.android.ChatState
import app.ciranda.android.Engine
import app.ciranda.android.Event
import app.ciranda.android.MainActivity
import app.ciranda.android.Message
import app.ciranda.android.Pictures
import app.ciranda.android.SessionState
import app.ciranda.android.Span
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * What the composer is doing besides writing: answering a message, or editing one of yours. It
 * belongs to the channel (on its server) it was started in, and is no use in another. Held as one
 * thing, not as a flag for each, so that it cannot be both.
 */
private enum class AsideKind { Reply, Edit }

private data class Aside(val where: String, val kind: AsideKind, val message: Message)

private val aside = MutableStateFlow<Aside?>(null)

/** Where a chat is: a channel, or a private conversation (`dm`), by id, with the name it goes by. */
@androidx.compose.runtime.Immutable
data class Place(val id: Long, val dm: Boolean, val name: String) {
    /** What its pictures are asked for as (`Pictures`): a private one's are sealed. */
    val pictureKind: String get() = if (dm) "dm:$id" else "picture"
}

/** What was being written in each chat, kept while the app runs: leaving one for the list is not giving up on it. */
private val drafts = HashMap<String, String>()

private fun where(s: SessionState, place: Place) = "${s.url}#${if (place.dm) "dm" else ""}${place.id}"

/** Messages by the same person this close together share one header. */
private const val GROUP_WINDOW_MS = 7 * 60 * 1000L
private val QUICK = listOf("👍", "❤️", "😂", "😮", "😢", "🔥")

/** A message with what its place in the list decides: under the last one's header, or after a new day's divider. */
private class ChatRow(val message: Message, val grouped: Boolean, val newDay: Boolean)

/** The rows newest first, as the list draws them from the bottom; worked out once per update, not per redraw. */
private fun rowsOf(messages: List<Message>): List<ChatRow> {
    val zone = ZoneId.systemDefault()
    fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
    val rows = ArrayList<ChatRow>(messages.size)
    var before: Message? = null
    var beforeDay = 0L
    for (m in messages) {
        val d = day(m.createdAt)
        val newDay = before == null || d != beforeDay
        val grouped = before != null && !newDay && before.userId == m.userId && m.reply == null &&
            m.createdAt - before.createdAt < GROUP_WINDOW_MS
        rows += ChatRow(m, grouped, newDay)
        before = m
        beforeDay = d
    }
    return rows.asReversed()
}

@Composable
fun ChatView(activity: MainActivity, s: SessionState, chat: ChatState, place: Place, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    // Each channel opens at its newest message, not where the last one was left.
    val list = remember(chat.channelId) { LazyListState() }
    var viewer by remember { mutableStateOf<Viewing?>(null) }
    val rows = remember(chat.messages) { rowsOf(chat.messages) }
    LaunchedEffect(chat.channelId, list) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            val c = (if (place.dm) Engine.privateChat else Engine.chat).value ?: return@collect
            if (c.moreBefore && !c.loadingOlder && last >= c.messages.size - 10) Engine.send(if (place.dm) "dmOlder" else "older")
        }
    }
    // Scrolled to the newest when a message arrives while at the bottom.
    LaunchedEffect(chat.messages.lastOrNull()?.id) {
        if (list.firstVisibleItemIndex <= 1) list.animateScrollToItem(0)
    }
    if (!chat.loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (chat.error != null) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(chat.error, color = p.danger, textAlign = TextAlign.Center)
                    TextButton({ if (place.dm) Engine.send("dmOpen", "id" to place.id) else Engine.send("open", "channelId" to chat.channelId) }) {
                        Text(tr("Try again", "Tentar de novo"))
                    }
                }
            } else {
                LoadingIndicator()
            }
        }
        return
    }
    // Far enough up that the newest is out of sight: the way back is offered.
    val away by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 3 } }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, reverseLayout = true, contentPadding = PaddingValues(vertical = 6.dp)) {
            items(rows, key = { it.message.id }, contentType = { "message" }) { row ->
                Column {
                    if (row.newDay) DayDivider(row.message.createdAt)
                    MessageRow(s, place, row.message, row.grouped, onPicture = { viewer = it }, onProfile = onProfile)
                }
            }
            item(key = "top") {
                if (chat.loadingOlder) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
                } else if (!chat.moreBefore) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        if (place.dm) {
                            Icon(Glyph.Lock, null, tint = p.faint, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            if (place.dm) tr("Only the two of you can read this", "Só vocês dois conseguem ler") else tr("Start of #${place.name}", "Começo de #${place.name}"),
                            color = p.faint, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            away, Modifier.align(Alignment.BottomEnd).padding(12.dp),
            enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.8f),
            exit = fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.8f),
        ) {
            Box(
                Modifier.size(44.dp).clip(Radius.Control).background(p.popover).border(1.dp, p.strong, Radius.Control)
                    .clickable(role = Role.Button, onClickLabel = tr("Go to the latest message", "Ir para a mensagem mais recente")) {
                        scope.launch { list.animateScrollToItem(0) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Glyph.ChevronDown, tr("Latest messages", "Mensagens mais recentes"), tint = p.text)
            }
        }
    }
    viewer?.let { v -> PictureViewer(activity, v) { viewer = null } }
}

@Composable
private fun DayDivider(at: Long) {
    val p = LocalPalette.current
    val day = remember(at) { DateFormat.getDateInstance(DateFormat.LONG).format(Date(at)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = p.border)
        Label(day, Modifier.padding(horizontal = 10.dp))
        HorizontalDivider(Modifier.weight(1f), color = p.border)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(s: SessionState, place: Place, m: Message, grouped: Boolean, onPicture: (Viewing) -> Unit, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // The name's touch area, grown to 48dp, would cover the start of the message under it.
    val touch = LocalViewConfiguration.current
    val exactTouch = remember(touch) {
        object : ViewConfiguration by touch {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }
    val mine = m.userId == s.me.id
    val sealed = m.call != null || m.unreadable
    val user = s.user(m.userId)
    val forMe = remember(m.blocks) { m.blocks.any { b -> b.lines.any { l -> l.any { it.mentionsMe } } } }
    Box {
        Column(
            Modifier.fillMaxWidth()
                .then(if (forMe) Modifier.background(p.tint(p.warning)).startBorder(p.warning) else Modifier)
                .combinedClickable(
                    onClick = {},
                    onLongClickLabel = tr("Message options", "Opções da mensagem"),
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu = true
                    },
                )
                .padding(start = 12.dp, end = 12.dp, top = if (forMe) 6.dp else if (grouped) 1.dp else 10.dp, bottom = if (forMe) 6.dp else 1.dp),
        ) {
            // Whoever wrote it, tapped (the picture or the name): their profile.
            val profile = tr("Open profile", "Abrir perfil")
            val toProfile = m.userId?.let { id -> Modifier.clickable(role = Role.Button, onClickLabel = profile) { onProfile(id) } } ?: Modifier
            m.reply?.let { r -> ReplyLine(s, r.userId, r.body.ifEmpty { r.attachmentName ?: "" }) }
            Row {
                if (grouped) {
                    Spacer(Modifier.width(48.dp))
                } else {
                    Avatar(m.author, user?.avatarHash ?: m.avatar, size = 38.dp, modifier = Modifier.clip(CircleShape).then(toProfile))
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (!grouped) {
                        val time = remember(m.createdAt) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(m.createdAt)) }
                        Row {
                            CompositionLocalProvider(LocalViewConfiguration provides exactTouch) {
                                Text(
                                    m.author, color = p.text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.alignByBaseline().clip(RoundedCornerShape(4.dp)).then(toProfile),
                                )
                            }
                            Box(Modifier.align(Alignment.CenterVertically)) { RoleMark(user?.role, 14.dp) }
                            Spacer(Modifier.width(8.dp))
                            Text(time, color = p.faint, style = MonoSmall, modifier = Modifier.alignByBaseline())
                        }
                    }
                    when {
                        m.call != null -> CallLine(m.call)
                        m.outOfPlace -> SealedNote(
                            Glyph.Lock,
                            tr("Refused: the server moved or repeated this message.", "Recusada: o servidor moveu ou repetiu esta mensagem."),
                        )
                        m.unreadable -> SealedNote(
                            Glyph.Lock,
                            tr("Locked with a key this phone doesn't have", "Trancada com uma chave que este celular não tem"),
                        )
                        m.body.isNotEmpty() -> Body(m)
                    }
                    if (m.edited) Text(tr("(edited)", "(editada)"), color = p.faint, style = MaterialTheme.typography.labelSmall)
                    m.attachmentHash?.let { Attachment(m, it, place, onPicture) }
                    if (m.reactions.isNotEmpty()) Reactions(s, m, place)
                    if (m.unconfirmed) {
                        Text(
                            tr("Sent with a key you haven't confirmed", "Enviada com uma chave que você não confirmou"),
                            color = p.warning, style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
        DropdownMenu(menu, { menu = false }) {
            // A call's line, or a message that didn't open, can't be answered nor reacted to.
            if (!sealed) {
                Row(Modifier.padding(horizontal = 8.dp)) {
                    for (e in QUICK) {
                        Text(
                            e, fontSize = 22.sp,
                            modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) {
                                menu = false
                                react(s, place, m, e)
                            }.padding(8.dp),
                        )
                    }
                }
                MenuItem(Glyph.Reply, tr("Reply", "Responder")) {
                    menu = false
                    aside.value = Aside(where(s, place), AsideKind.Reply, m)
                }
            }
            if (m.body.isNotEmpty()) {
                MenuItem(Glyph.Copy, tr("Copy text", "Copiar texto")) {
                    menu = false
                    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("message", m.body))
                }
            }
            if (mine && !sealed) {
                MenuItem(Glyph.Edit, tr("Edit", "Editar")) {
                    menu = false
                    aside.value = Aside(where(s, place), AsideKind.Edit, m)
                }
            }
            // In a private conversation it goes for both, and only its writer can; no admin there.
            if (mine || (s.me.admin && !place.dm)) {
                MenuItem(Glyph.Delete, tr("Delete", "Apagar"), danger = true) {
                    menu = false
                    deleting = true
                }
            }
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(tr("Delete this message?", "Apagar esta mensagem?")) },
            text = {
                Text(
                    if (place.dm) tr("It goes for both of you. This can't be undone.", "Ela some para os dois. Não dá para desfazer.") else tr("This can't be undone.", "Não dá para desfazer."),
                )
            },
            confirmButton = {
                Button({
                    deleting = false
                    Engine.send(if (place.dm) "dmDelete" else "delete", "id" to m.id)
                }, kind = Kind.Danger) { Text(tr("Delete", "Apagar")) }
            },
            dismissButton = { Button({ deleting = false }, kind = Kind.Standard) { Text(tr("Cancel", "Cancelar")) } },
        )
    }
}

/**
 * Your `emoji` on a message, or off it if it is there. A channel's reactions are one each; a
 * private conversation's are sealed as your whole set, which the engine keeps.
 */
private fun react(s: SessionState, place: Place, m: Message, emoji: String) {
    if (place.dm) {
        Engine.send("dmReact", "id" to m.id, "emoji" to emoji)
    } else {
        val on = m.reactions.none { it.emoji == emoji && s.me.id in it.userIds }
        Engine.send("react", "id" to m.id, "emoji" to emoji, "on" to on)
    }
}

/** A private call, in the conversation it was in. */
@Composable
private fun CallLine(text: String) {
    val p = LocalPalette.current
    Row(
        Modifier.padding(vertical = 3.dp).clip(CircleShape).background(p.layer).border(1.dp, p.border, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Phone, null, tint = p.muted, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = p.muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** A line in place of the words of a message that didn't open here. */
@Composable
private fun SealedNote(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val p = LocalPalette.current
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = p.muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = p.muted, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyMedium)
    }
}

/** What a message answers, over it, with a line that turns down to who wrote it. */
@Composable
private fun ReplyLine(s: SessionState, userId: Long?, text: String) {
    val p = LocalPalette.current
    val user = s.user(userId)
    val name = user?.name ?: tr("someone", "alguém")
    Row(Modifier.padding(bottom = 3.dp).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(48.dp).fillMaxHeight()) {
            val x = 19.dp.toPx()
            val turn = 6.dp.toPx()
            val y = size.height / 2
            val line = Path().apply {
                moveTo(x, size.height)
                lineTo(x, y + turn)
                quadraticTo(x, y, x + turn, y)
                lineTo(size.width - 5.dp.toPx(), y)
            }
            drawPath(line, p.strong, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
        }
        Avatar(name, user?.avatarHash, size = 17.dp)
        Spacer(Modifier.width(6.dp))
        Text(name, color = p.muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text(text, color = p.faint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Body(m: Message) {
    val p = LocalPalette.current
    val size = if (m.emojiOnly) 34.sp else MaterialTheme.typography.bodyLarge.fontSize
    for (b in m.blocks) {
        when (b.kind) {
            BlockKind.Code -> Text(
                b.code ?: "", fontFamily = GeistMono, color = p.text, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 3.dp).fillMaxWidth().clip(Radius.Inner).background(p.well).border(1.dp, p.border, Radius.Inner)
                    .horizontalScroll(rememberScrollState()).padding(10.dp),
            )
            // The bar is as tall as the quote: the row is as tall as its text, and the bar takes that.
            BlockKind.Quote -> Row(Modifier.padding(vertical = 2.dp).height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(p.strong))
                Spacer(Modifier.width(8.dp))
                Column { for (l in b.lines) Line(l, size) }
            }
            BlockKind.List -> Column {
                b.lines.forEachIndexed { i, l ->
                    Row {
                        Text(if (b.ordered) "${i + 1}." else "•", color = p.muted, modifier = Modifier.width(20.dp))
                        Line(l, size)
                    }
                }
            }
            BlockKind.Heading -> for (l in b.lines) Line(l, if (b.level <= 1) 22.sp else 19.sp, bold = true)
            BlockKind.Paragraph -> for (l in b.lines) Line(l, size)
        }
    }
}

/** A line of spans as styled text, and the pictures its custom emojis stand in for. */
private class Styled(val text: AnnotatedString, val inline: Map<String, InlineTextContent>)

private fun styled(spans: List<Span>, bold: Boolean, p: Palette): Styled {
    val inline = mutableMapOf<String, InlineTextContent>()
    val text = buildAnnotatedString {
        for ((i, sp) in spans.withIndex()) {
            val style = SpanStyle(
                fontWeight = if (sp.bold || bold) FontWeight.Bold else null,
                fontStyle = if (sp.italic) FontStyle.Italic else null,
                textDecoration = if (sp.strike) TextDecoration.LineThrough else null,
            )
            when {
                sp.custom != null -> {
                    val id = "e$i"
                    val hash = sp.custom
                    inline[id] = InlineTextContent(Placeholder(1.3.em, 1.3.em, PlaceholderVerticalAlign.TextCenter)) {
                        val pic = Pictures.get(hash)
                        if (pic != null) Image(pic, sp.emojiName, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    appendInlineContent(id, ":${sp.emojiName}:")
                }
                sp.code != null -> withStyle(SpanStyle(fontFamily = GeistMono, fontSize = 0.9.em, background = p.raised)) { append(sp.code) }
                sp.mention != null -> withStyle(
                    SpanStyle(color = p.accentText, fontWeight = FontWeight.Medium, background = p.accentSoft),
                ) { append(sp.mention) }
                sp.url != null -> withLink(LinkAnnotation.Url(sp.url, TextLinkStyles(SpanStyle(color = p.accentText, textDecoration = TextDecoration.Underline)))) {
                    withStyle(style) { append(sp.text ?: sp.url) }
                }
                else -> withStyle(style) { append(sp.text ?: "") }
            }
        }
    }
    return Styled(text, inline)
}

@Composable
private fun Line(spans: List<Span>, size: TextUnit, bold: Boolean = false) {
    val p = LocalPalette.current
    // Built when the line changes, not on every redraw of the row it is in.
    val line = remember(spans, bold, p) { styled(spans, bold, p) }
    val base = MaterialTheme.typography.bodyLarge
    // Bigger text (a heading, an emoji on its own) needs a taller line than the body's, or it is cut.
    val lineHeight = if (size.value <= base.fontSize.value) base.lineHeight else (size.value * 1.25f).sp
    Text(line.text, color = p.text, fontSize = size, inlineContent = line.inline, style = base.copy(fontSize = size, lineHeight = lineHeight))
}

@Composable
private fun Attachment(m: Message, hash: String, place: Place, onPicture: (Viewing) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val image = m.mediaType == "image" && (m.attachmentBytes ?: 0) <= 64L shl 20
    if (image && !Pictures.failed(hash)) {
        val pic = Pictures.get(hash, place.pictureKind)
        Box(
            Modifier.padding(top = 4.dp).widthIn(max = 300.dp).heightIn(min = 80.dp, max = 320.dp).clip(Radius.Card)
                .background(p.layer).border(1.dp, p.border, Radius.Card).clickable(role = Role.Button, onClickLabel = tr("Open picture", "Abrir imagem")) { onPicture(Viewing(hash, m.attachmentName, place.pictureKind)) }
                .semantics { contentDescription = m.attachmentName ?: "" },
            contentAlignment = Alignment.Center,
        ) {
            if (pic != null) {
                Image(pic, null, contentScale = ContentScale.Fit)
            } else {
                CircularProgressIndicator(Modifier.size(24.dp).padding(2.dp))
            }
        }
        return
    }
    Row(
        Modifier.padding(top = 4.dp).widthIn(max = 320.dp).clip(Radius.Card).background(p.layer).border(1.dp, p.border, Radius.Card)
            .clickable(role = Role.Button, onClickLabel = tr("Download", "Baixar")) {
                if (place.dm) {
                    Engine.send("dmFile", "conversationId" to place.id, "hash" to hash)
                } else {
                    Engine.send("file", "hash" to hash, "name" to m.attachmentName, "size" to m.attachmentBytes)
                }
                android.widget.Toast.makeText(ctx, tr("Downloading…", "Baixando…"), android.widget.Toast.LENGTH_SHORT).show()
            }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(Glyph.Paperclip, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(m.attachmentName ?: tr("File", "Arquivo"), color = p.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            m.attachmentBytes?.let { Text(formatBytes(it), color = p.faint, style = MonoSmall) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Reactions(s: SessionState, m: Message, place: Place) {
    val p = LocalPalette.current
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (r in m.reactions) {
            val mine = s.me.id in r.userIds
            val custom = s.emojis.firstOrNull { ":${it.name}:" == r.emoji || it.name == r.emoji }
            Row(
                Modifier.heightIn(min = 32.dp).clip(CircleShape).background(if (mine) p.accentSoft else p.layer)
                    .border(1.dp, if (mine) p.accent.copy(alpha = 0.5f) else p.border, CircleShape)
                    .toggleable(mine, role = Role.Switch) { react(s, place, m, r.emoji) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pic = custom?.let { Pictures.get(it.hash) }
                if (pic != null) Image(pic, r.emoji, Modifier.size(18.dp)) else Text(r.emoji, fontSize = 15.sp)
                Spacer(Modifier.width(6.dp))
                Text("${r.count}", color = if (mine) p.accentText else p.muted, style = MonoSmall)
            }
        }
    }
}

/** A picture opened from the chat: its hash, and the name it was sent with. */
class Viewing(val hash: String, val name: String?, val kind: String = "picture")

@Composable
fun PictureViewer(activity: MainActivity, picture: Viewing, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = tr("Close", "Fechar"), onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Pictures.get(picture.hash, picture.kind)?.let { Image(it, picture.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            val dark = Color.Black.copy(alpha = 0.5f)
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton({ activity.sharePicture(picture.hash) }, fill = dark) {
                    Icon(Glyph.Share, tr("Share", "Compartilhar"), tint = Color.White)
                }
                IconButton({ activity.savePicture(picture.hash, picture.name) }, fill = dark) {
                    Icon(Glyph.Download, tr("Save to gallery", "Salvar na galeria"), tint = Color.White)
                }
                // Tapping anywhere closes it; this is for whoever does not know that.
                IconButton(onClose, fill = dark) { Icon(Glyph.Close, tr("Close", "Fechar"), tint = Color.White) }
            }
        }
    }
}

@Composable
fun Composer(activity: MainActivity, s: SessionState, place: Place) {
    val p = LocalPalette.current
    val here = where(s, place)
    var text by rememberSaveable(here) { mutableStateOf(drafts[here] ?: "") }
    val now = aside.collectAsState().value?.takeIf { it.where == here }
    val reply = now?.takeIf { it.kind == AsideKind.Reply }?.message
    val edit = now?.takeIf { it.kind == AsideKind.Edit }?.message
    var uploading by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(here) {
        Engine.events.collect { e ->
            when {
                e is Event.Uploading -> {
                    uploading = e.on
                    // The caption went with the file.
                    if (e.on) text = ""
                }
                // Not sent: the text comes back, unless something else was typed since.
                e is Event.SendFailed && e.channelId == place.id && e.private == place.dm && text.isBlank() -> text = e.body
            }
        }
    }
    LaunchedEffect(edit?.id) { edit?.let { text = it.body } }
    // An edit is not a draft: leaving in the middle of one keeps nothing.
    LaunchedEffect(text, edit == null) {
        if (edit == null && text.isNotBlank()) drafts[here] = text else drafts.remove(here)
    }
    // Answering or editing is for writing: the keyboard comes up with it.
    LaunchedEffect(now?.message?.id, now?.kind) {
        if (now != null) {
            try {
                focus.requestFocus()
            } catch (_: IllegalStateException) {
            }
        }
    }
    val canSend = text.isNotBlank()
    val sendFill by animateColorAsState(if (canSend) p.accent else Color.Transparent, tween(120), label = "send")
    val touches = remember { MutableInteractionSource() }
    val writing by touches.collectIsFocusedAsState()
    // Clear of the navigation bar; while typing, of the keyboard.
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp)) {
        val banner = when {
            edit != null -> tr("Editing your message", "Editando sua mensagem")
            reply != null -> tr("Replying to ${reply.author}", "Respondendo a ${reply.author}")
            uploading -> tr("Sending file…", "Enviando arquivo…")
            else -> null
        }
        banner?.let {
            Row(
                Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(Radius.Control).background(p.layer).border(1.dp, p.border, Radius.Control).heightIn(min = 44.dp).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (edit != null) Glyph.Edit else if (reply != null) Glyph.Reply else Glyph.Paperclip, null, Modifier.size(17.dp), tint = p.accentText)
                Spacer(Modifier.width(10.dp))
                Text(it, color = p.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (!uploading) {
                    IconButton({
                        aside.value = null
                        if (edit != null) text = ""
                    }) {
                        Icon(Glyph.Close, tr("Cancel", "Cancelar"), tint = p.muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        // One box for the file, the words and the button, as the desktop has it.
        Row(
            Modifier.fillMaxWidth().clip(Radius.Menu).background(p.raised).border(1.dp, if (writing) p.accent else p.border, Radius.Menu),
            verticalAlignment = Alignment.Bottom,
        ) {
            IconButton({ activity.pickAttachment(place.id, text, place.dm) }, enabled = edit == null && !uploading) {
                Icon(Glyph.Plus, tr("Send a file", "Enviar arquivo"), tint = p.muted)
            }
            BasicTextField(
                text, { text = it },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 160.dp).focusRequester(focus),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text), cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), interactionSource = touches,
            ) { inner ->
                Box(Modifier.padding(horizontal = 4.dp, vertical = 13.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text(
                            if (place.dm) tr("Message", "Mensagem") else tr("Message #${place.name}", "Mensagem em #${place.name}"),
                            color = p.faint, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            }
            IconButton(
                {
                    val body = text.trim()
                    if (body.isEmpty()) return@IconButton
                    val e = edit
                    val r = reply
                    when {
                        place.dm && e != null -> Engine.send("dmEdit", "id" to e.id, "body" to body)
                        place.dm -> Engine.send("dmSend", "id" to place.id, "body" to body, "replyTo" to r?.id)
                        e != null -> Engine.send("edit", "id" to e.id, "body" to body)
                        r != null -> Engine.send("send", "channelId" to place.id, "body" to body, "replyTo" to r.id)
                        else -> Engine.send("send", "channelId" to place.id, "body" to body)
                    }
                    text = ""
                    aside.value = null
                },
                fill = sendFill,
            ) {
                Icon(Glyph.Send, tr("Send", "Enviar"), Modifier.size(20.dp), tint = if (canSend) p.onAccent else p.faint)
            }
        }
    }
}
