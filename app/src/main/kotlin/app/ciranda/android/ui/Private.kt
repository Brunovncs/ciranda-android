package app.ciranda.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ciranda.android.ChatState
import app.ciranda.android.Engine
import app.ciranda.android.Event
import app.ciranda.android.KeyState
import app.ciranda.android.MainActivity
import app.ciranda.android.Notifier
import app.ciranda.android.OpenConversation
import app.ciranda.android.SessionState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** A question or a page about private conversations, over everything; one at a time. */
sealed interface PrivateDialog {
    data object Unlock : PrivateDialog
    data object Reset : PrivateDialog
    /** The recovery key, shown; `renew` makes a new one first. */
    data class Recovery(val renew: Boolean = false) : PrivateDialog
    data object NewRecovery : PrivateDialog
    data class Safety(val userId: Long) : PrivateDialog
    data class Clear(val conversationId: Long, val userId: Long) : PrivateDialog
    data class Block(val userId: Long, val on: Boolean) : PrivateDialog
}

/**
 * The private conversations as the server screen uses them: which one is on screen, how many
 * are unread, and the dialogs they ask.
 */
@Stable
class Privates(val activity: MainActivity) {
    var session: SessionState? = null
    var dialog by mutableStateOf<PrivateDialog?>(null)

    private val st get() = session?.private

    /** The conversation on screen, if one is. */
    val open: Long? get() = st?.open?.id
    val unreadCount: Int get() = st?.unread ?: 0

    /** Whether the server has private conversations at all. */
    val available: Boolean get() = st?.state?.let { it != KeyState.Unsupported } ?: false

    fun openWith(userId: Long) = Engine.send("dmWith", "userId" to userId)
    fun openConversation(id: Long) = Engine.send("dmOpen", "id" to id)
    fun close() {
        if (open != null) Engine.send("dmClose")
    }

    @Composable
    fun Dialogs() {
        val s = session ?: return
        when (val d = dialog) {
            null -> {}
            PrivateDialog.Unlock -> UnlockDialog(this)
            PrivateDialog.Reset -> Confirm(
                tr("Start over without the key?", "Recomeçar sem a chave?"),
                tr(
                    "You get a new key. Your old private messages stay locked for you, and the people you talk to are told that your key changed.",
                    "Você ganha uma chave nova. Suas mensagens privadas antigas continuam trancadas para você, e quem conversa com você é avisado de que sua chave mudou.",
                ),
                tr("Start over", "Recomeçar"), danger = true,
            ) {
                Engine.send("dmReset")
                dialog = null
            }
            is PrivateDialog.Recovery -> RecoveryDialog(this, d.renew)
            PrivateDialog.NewRecovery -> Confirm(
                tr("Make a new recovery key?", "Gerar uma nova chave de recuperação?"),
                tr("The old one stops working. Your messages stay.", "A antiga para de funcionar. Suas mensagens continuam."),
                tr("Make a new one", "Gerar nova"),
            ) {
                dialog = PrivateDialog.Recovery(renew = true)
            }
            is PrivateDialog.Safety -> SafetyDialog(this, s, d.userId)
            is PrivateDialog.Clear -> {
                val name = s.user(d.userId)?.name ?: tr("The other person", "A outra pessoa")
                Confirm(
                    tr("Delete this conversation?", "Apagar esta conversa?"),
                    tr(
                        "It goes for you only: $name keeps it and isn't told. This can't be undone.",
                        "Some só para você: $name continua com ela e não é avisado. Não dá para desfazer.",
                    ),
                    tr("Delete", "Apagar"), danger = true,
                ) {
                    Engine.send("dmClear", "id" to d.conversationId)
                    dialog = null
                }
            }
            is PrivateDialog.Block -> {
                val name = s.user(d.userId)?.name ?: ""
                if (d.on) {
                    Confirm(
                        tr("Block $name?", "Bloquear $name?"),
                        tr(
                            "Neither of you can message the other until you unblock them. They aren't told.",
                            "Nenhum dos dois manda mensagens ao outro até você desbloquear. A pessoa não é avisada.",
                        ),
                        tr("Block", "Bloquear"), danger = true,
                    ) {
                        Engine.send("dmBlock", "userId" to d.userId, "on" to true)
                        dialog = null
                    }
                } else {
                    Engine.send("dmBlock", "userId" to d.userId, "on" to false)
                    dialog = null
                }
            }
        }
    }

    @Composable
    private fun Confirm(title: String, text: String, ok: String, danger: Boolean = false, onOk: () -> Unit) {
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                Button(onOk, kind = if (danger) Kind.Danger else Kind.Primary) { Text(ok) }
            },
            dismissButton = { Button({ dialog = null }, kind = Kind.Standard) { Text(tr("Cancel", "Cancelar")) } },
        )
    }
}

@Composable
fun rememberPrivate(activity: MainActivity, s: SessionState): Privates {
    val privates = remember(activity) { Privates(activity) }
    privates.session = s
    // A conversation on screen has nothing left to tell in a notification.
    val resumed by activity.resumes.collectAsState()
    val open = s.private.open?.id
    LaunchedEffect(s.url, s.me.nickname, open, resumed) {
        open?.let { Notifier.seenPrivate(activity, s.url, s.me.nickname, it) }
    }
    return privates
}

/** The top of a private conversation: who it is with, the call, and its menu. */
@Composable
fun PrivateTopBar(privates: Privates, s: SessionState, open: OpenConversation, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    val peer = s.user(open.peer)
    val name = peer?.name ?: tr("Someone", "Alguém")
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 58.dp).bottomBorder(p.border).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton({ privates.close() }) { Icon(Glyph.ArrowLeft, tr("Back", "Voltar"), tint = p.text) }
        Row(
            Modifier.weight(1f).clip(Radius.Icon)
                .clickable(role = Role.Button, onClickLabel = tr("Open profile", "Abrir perfil")) { onProfile(open.peer) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PersonAvatar(name, peer?.avatarHash, open.peer in s.online, 36.dp, dot = 13.dp, inVoice = s.roomOf(open.peer) != null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                    )
                    if (open.verified) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Glyph.ShieldCheck, tr("Safety number checked", "Código de segurança conferido"), tint = p.success, modifier = Modifier.size(16.dp))
                    }
                }
                val room = s.roomOf(open.peer)
                when {
                    !s.up -> Text(tr("Reconnecting…", "Reconectando…"), color = p.warning, style = MaterialTheme.typography.labelSmall)
                    room != null -> Text(tr("In ${room.name}", "Em ${room.name}"), color = p.faint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        // A call needs their key, as a message does; one already with them just shows again.
        val voice by Engine.voice.collectAsState()
        val inThisCall = voice?.conversationId == open.id
        if (inThisCall || (open.peerHasKey && !open.blocked && s.private.state == KeyState.Ready)) {
            IconButton({ if (inThisCall) privates.activity.openCall() else privates.activity.call(open.id) }) {
                Icon(Glyph.Phone, if (inThisCall) tr("Back to the call", "Voltar para a chamada") else tr("Call $name", "Ligar para $name"), tint = if (inThisCall) p.success else p.text)
            }
        }
        Box {
            IconButton({ menu = true }) { Icon(Glyph.More, tr("More", "Mais"), tint = p.text) }
            DropdownMenu(menu, { menu = false }) {
                MenuItem(Glyph.ShieldCheck, tr("Safety number", "Código de segurança")) {
                    menu = false
                    privates.dialog = PrivateDialog.Safety(open.peer)
                }
                MenuItem(Glyph.Ban, if (open.blocked) tr("Unblock", "Desbloquear") else tr("Block", "Bloquear")) {
                    menu = false
                    privates.dialog = PrivateDialog.Block(open.peer, !open.blocked)
                }
                MenuItem(Glyph.Delete, tr("Delete conversation", "Apagar conversa"), danger = true) {
                    menu = false
                    privates.dialog = PrivateDialog.Clear(open.id, open.peer)
                }
            }
        }
    }
}

/** The conversation on screen, with the notice above it while the other person's key changed. */
@Composable
fun PrivateChat(activity: MainActivity, privates: Privates, s: SessionState, open: OpenConversation, onProfile: (Long) -> Unit) {
    val p = LocalPalette.current
    val latest by Engine.privateChat.collectAsState()
    // The engine lets go of the conversation as it closes; it is still drawn while it slides away.
    val last = remember { arrayOfNulls<ChatState>(1) }
    latest?.takeIf { it.channelId == open.id }?.let { last[0] = it }
    val chat = last[0]
    val name = s.user(open.peer)?.name ?: tr("Someone", "Alguém")
    Column(Modifier.fillMaxSize()) {
        if (open.keyChanged) {
            Column(
                Modifier.padding(8.dp).fillMaxWidth().clip(Radius.Control).background(p.tint(p.warning)).border(1.dp, p.warning.copy(alpha = 0.4f), Radius.Control)
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Glyph.ShieldAlert, null, tint = p.warning, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (open.held != null) {
                            tr(
                                "$name's security key changed and your message wasn't sent. If you weren't expecting it, compare your safety number.",
                                "A chave de segurança de $name mudou e sua mensagem não foi enviada. Se você não esperava por isso, comparem o código de segurança.",
                            )
                        } else {
                            tr(
                                "$name's security key changed. Nothing is sent until you accept the new one. If you weren't expecting it, compare your safety number.",
                                "A chave de segurança de $name mudou. Nada é enviado até você aceitar a nova. Se você não esperava por isso, comparem o código de segurança.",
                            )
                        },
                        color = p.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ privates.dialog = PrivateDialog.Safety(open.peer) }) { Text(tr("Compare", "Comparar")) }
                    TextButton({ Engine.send("dmAccept", "userId" to open.peer, "send" to (open.held != null)) }) {
                        Text(if (open.held != null) tr("Accept and send", "Aceitar e enviar") else tr("Accept new key", "Aceitar nova chave"))
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            if (chat != null) {
                FadeIn { ChatView(activity, s, chat, Place(open.id, true, name), onProfile) }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            }
        }
    }
}

/** The box to write in, or why it can't be written in. */
@Composable
fun PrivateComposer(activity: MainActivity, privates: Privates, s: SessionState, open: OpenConversation) {
    val p = LocalPalette.current
    val name = s.user(open.peer)?.name ?: tr("Someone", "Alguém")
    val (why, action) = when {
        open.blocked -> tr("You blocked $name.", "Você bloqueou $name.") to
            (tr("Unblock", "Desbloquear") to { privates.dialog = PrivateDialog.Block(open.peer, false) })
        s.private.state == KeyState.Locked -> tr("Private messages are locked on this phone.", "Mensagens privadas trancadas neste celular.") to
            (tr("Unlock", "Desbloquear") to { privates.dialog = PrivateDialog.Unlock })
        s.private.state == KeyState.Ready && !open.peerHasKey -> tr(
            "$name needs to open an updated Ciranda first.",
            "$name precisa abrir o Ciranda atualizado antes.",
        ) to null
        s.private.state == KeyState.Failed -> tr(
            "Private messages aren't available right now.",
            "As mensagens privadas não estão disponíveis agora.",
        ) to null
        s.private.state == KeyState.Loading -> tr("Getting ready…", "Preparando…") to null
        else -> null to null
    }
    if (why == null) {
        Composer(activity, s, Place(open.id, true, name))
        return
    }
    Row(
        Modifier.navigationBarsPadding().padding(8.dp).fillMaxWidth().clip(Radius.Menu).background(p.layer).border(1.dp, p.border, Radius.Menu)
            .heightIn(min = 50.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(why, color = p.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        action?.let { (label, go) -> TextButton(go) { Text(label) } }
    }
}

/** What keeps the private conversations from this phone, or what is left to do about them; nothing, most of the time. */
@Composable
fun PrivateNotice(privates: Privates, s: SessionState) {
    val p = LocalPalette.current
    val st = s.private
    val (text, action) = when {
        st.state == KeyState.Failed -> (st.error ?: tr("Private messages aren't available right now.", "Mensagens privadas indisponíveis agora.")) to null
        st.state == KeyState.Locked -> tr("Private messages are locked on this phone", "Mensagens privadas trancadas neste celular") to
            (tr("Unlock", "Desbloquear") to { privates.dialog = PrivateDialog.Unlock })
        st.state == KeyState.Ready && st.needsBackup -> tr("Save your recovery key", "Guarde sua chave de recuperação") to
            (tr("See key", "Ver chave") to { privates.dialog = PrivateDialog.Recovery() })
        else -> return
    }
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth().clip(Radius.Control).background(p.accentSoft)
            .border(1.dp, p.accent.copy(alpha = 0.4f), Radius.Control).heightIn(min = 50.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Key, null, tint = p.accentText, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = p.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        action?.let { (label, go) -> TextButton(go) { Text(label) } }
    }
}

/** The recovery key typed on a phone that doesn't have this account's key yet. */
@Composable
private fun UnlockDialog(privates: Privates) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        Engine.events.collect { e ->
            if (e is Event.Unlocked) {
                if (e.ok) {
                    Toast.makeText(ctx, tr("Unlocked.", "Desbloqueado."), Toast.LENGTH_LONG).show()
                    privates.dialog = null
                } else {
                    wrong = true
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = { privates.dialog = null },
        title = { Text(tr("Unlock private messages", "Desbloquear mensagens privadas")) },
        text = {
            Column {
                Field(
                    key, { key = it; wrong = false }, tr("Recovery key", "Chave de recuperação"), Modifier.fillMaxWidth().focusRequester(focus), "XXXX-XXXX-…",
                    isError = wrong,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = GeistMono),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                )
                if (wrong) {
                    Text(
                        tr(
                            "Wrong key. Check each group of four.",
                            "Chave errada. Confira cada grupo de quatro.",
                        ),
                        color = p.danger, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                TextButton({ privates.dialog = PrivateDialog.Reset }, Modifier.padding(top = 4.dp)) {
                    Text(tr("I lost my key", "Perdi minha chave"))
                }
            }
        },
        confirmButton = { Button({ Engine.send("dmUnlock", "key" to key) }, enabled = key.isNotBlank()) { Text(tr("Unlock", "Desbloquear")) } },
        dismissButton = { Button({ privates.dialog = null }, kind = Kind.Standard) { Text(tr("Cancel", "Cancelar")) } },
    )
}

/** The recovery key, shown until the person says they kept it somewhere safe. */
@Composable
private fun RecoveryDialog(privates: Privates, renew: Boolean) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    // Asked of the engine when the dialog opened; unknown until it answers.
    var key by remember { mutableStateOf<String?>(null) }
    var answered by remember { mutableStateOf(false) }
    var kept by remember { mutableStateOf(false) }
    LaunchedEffect(renew) {
        // Listening before asking: the engine may answer at once.
        launch(start = CoroutineStart.UNDISPATCHED) {
            Engine.events.collect { e ->
                if (e is Event.RecoveryKey) {
                    key = e.key
                    answered = true
                }
            }
        }
        Engine.send(if (renew) "dmNewRecovery" else "dmRecovery")
    }
    AlertDialog(
        onDismissRequest = { privates.dialog = null },
        title = { Text(tr("Your recovery key", "Sua chave de recuperação")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val k = key
                when {
                    !answered -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    k == null -> Text(
                        tr(
                            "You already saved it, and this phone doesn't keep a copy. If you lost it, make a new one: the old one stops working.",
                            "Você já guardou, e este celular não mantém uma cópia. Se perdeu, gere uma nova: a antiga para de funcionar.",
                        ),
                    )
                    else -> {
                        Text(
                            tr(
                                "It opens your private messages on another device or after reinstalling. Lose it and your devices, and they can't be recovered.",
                                "Abre suas mensagens privadas em outro aparelho ou depois de reinstalar. Se perder a chave e os aparelhos, não dá para recuperar.",
                            ),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            k, fontFamily = GeistMono, fontSize = 16.sp, lineHeight = 24.sp, color = p.text, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clip(Radius.Control).background(p.well).border(1.dp, p.border, Radius.Control).padding(12.dp),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                            TextButton({
                                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("recovery", k))
                                Toast.makeText(ctx, tr("Copied.", "Copiado."), Toast.LENGTH_SHORT).show()
                            }) { Text(tr("Copy", "Copiar")) }
                            TextButton({
                                privates.activity.saveTextFile(
                                    "ciranda-chave-de-recuperacao.txt",
                                    "Ciranda recovery key / Chave de recuperação do Ciranda\n\n$k\n\n" +
                                        tr("It opens your private messages on another device. Keep it to yourself.", "Ela abre suas mensagens privadas em outro aparelho. Não mostre a ninguém.") + "\n",
                                )
                            }) { Text(tr("Save file", "Salvar arquivo")) }
                        }
                        Text(tr("Never send it to anyone.", "Nunca envie para ninguém."), color = p.muted, style = MaterialTheme.typography.bodySmall)
                        Row(
                            Modifier.fillMaxWidth().clip(Radius.Inner).toggleable(kept, role = Role.Checkbox) { kept = it }.heightIn(min = 56.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(kept)
                            Spacer(Modifier.width(12.dp))
                            Text(tr("I saved it. It won't be shown again.", "Já guardei. Ela não será mostrada de novo."))
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                answered && key == null -> Button({ privates.dialog = PrivateDialog.NewRecovery }) { Text(tr("Make a new one", "Gerar uma nova")) }
                key != null -> Button({
                    Engine.send("dmBackedUp")
                    privates.dialog = null
                }, enabled = kept) { Text(tr("Done", "Pronto")) }
                else -> {}
            }
        },
        dismissButton = { Button({ privates.dialog = null }, kind = Kind.Standard) { Text(if (key != null) tr("Later", "Depois") else tr("Close", "Fechar")) } },
    )
}

/** The number both people compare, in a call or in person, to know nobody is in the middle. */
@Composable
private fun SafetyDialog(privates: Privates, s: SessionState, userId: Long) {
    val p = LocalPalette.current
    val name = s.user(userId)?.name ?: tr("them", "a pessoa")
    var number by remember { mutableStateOf<String?>(null) }
    var verified by remember { mutableStateOf(false) }
    var answered by remember { mutableStateOf(false) }
    LaunchedEffect(userId) {
        launch(start = CoroutineStart.UNDISPATCHED) {
            Engine.events.collect { e ->
                if (e is Event.SafetyNumber && e.userId == userId) {
                    number = e.number
                    verified = e.verified
                    answered = true
                }
            }
        }
        Engine.send("dmSafety", "userId" to userId)
    }
    AlertDialog(
        onDismissRequest = { privates.dialog = null },
        title = { Text(tr("Safety number", "Código de segurança")) },
        text = {
            Column {
                Text(
                    tr(
                        "Compare it with $name, in a call or in person. If it's the same on both screens, nobody is in the middle.",
                        "Compare com $name, numa chamada ou pessoalmente. Se for igual nas duas telas, ninguém está no meio.",
                    ),
                )
                Spacer(Modifier.height(12.dp))
                val n = number
                when {
                    !answered -> LoadingIndicator()
                    n == null -> Text(
                        tr("No number yet: one of you hasn't set up private messages.", "Ainda não há código: um de vocês não ativou as mensagens privadas."),
                        color = p.muted,
                    )
                    else -> {
                        val groups = n.split(' ', '\n').filter { it.isNotBlank() }
                        FlowRow(
                            Modifier.fillMaxWidth().clip(Radius.Control).background(p.well).border(1.dp, p.border, Radius.Control).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 3,
                        ) {
                            for (g in groups) Text(g, fontFamily = GeistMono, fontSize = 17.sp, color = p.text, modifier = Modifier.padding(horizontal = 6.dp))
                        }
                        if (verified) {
                            Text(tr("Checked", "Conferido"), color = p.success, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (number != null) {
                Button({
                    Engine.send("dmVerify", "userId" to userId, "on" to !verified)
                    privates.dialog = null
                }) { Text(if (verified) tr("Unmark as checked", "Desmarcar") else tr("They match", "São iguais")) }
            }
        },
        dismissButton = { Button({ privates.dialog = null }, kind = Kind.Standard) { Text(tr("Close", "Fechar")) } },
    )
}
