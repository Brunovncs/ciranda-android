package app.ciranda.android.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as SystemSettings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import app.ciranda.android.AppLock
import app.ciranda.android.AppState
import app.ciranda.android.Engine
import app.ciranda.android.Event
import app.ciranda.android.KeyState
import app.ciranda.android.MainActivity
import app.ciranda.android.News
import app.ciranda.android.Prefs
import app.ciranda.android.Ringer
import app.ciranda.android.SessionState
import app.ciranda.android.Settings
import app.ciranda.android.Updater
import kotlinx.coroutines.launch

/** What the settings' first page leads to. */
enum class SettingsPage { Voice, Privacy, Updates }

fun SettingsPage.title(): String = when (this) {
    SettingsPage.Voice -> tr("Voice and audio", "Voz e áudio")
    SettingsPage.Privacy -> tr("Privacy and security", "Privacidade e segurança")
    SettingsPage.Updates -> tr("Updates", "Atualizações")
}

private val LANGUAGES get() = listOf("" to tr("System", "Sistema"), "pt" to "Português", "en" to "English")

@Composable
fun SettingsTab(activity: MainActivity, state: AppState, s: SessionState, privates: Privates, page: SettingsPage?, onPage: (SettingsPage?) -> Unit) {
    // Each page starts from its top.
    key(page) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (page) {
                null -> MainPage(activity, state, s, onPage)
                SettingsPage.Voice -> VoicePage(state.settings)
                SettingsPage.Privacy -> PrivacyPage(activity, privates, s)
                SettingsPage.Updates -> UpdatesPage(activity, state)
            }
        }
    }
}

@Composable
private fun MainPage(activity: MainActivity, state: AppState, s: SessionState, onPage: (SettingsPage) -> Unit) {
    val p = LocalPalette.current
    var language by remember { mutableStateOf(false) }
    var themes by remember { mutableStateOf(false) }
    val theme by Prefs.theme.collectAsState()
    var leaving by remember { mutableStateOf(false) }
    val update by Updater.state.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(s.me.name, s.me.avatarHash, size = 54.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.me.name, color = p.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                RoleMark(s.me.role)
            }
            Text("@${s.me.nickname} · ${s.name}", color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Card { Notifications(activity) }
    Card {
        Link(Glyph.Mic, SettingsPage.Voice.title()) { onPage(SettingsPage.Voice) }
        Link(Glyph.Lock, SettingsPage.Privacy.title()) { onPage(SettingsPage.Privacy) }
        val out = update is Updater.State.Available || update is Updater.State.Ready
        Link(
            Glyph.Download, SettingsPage.Updates.title(),
            value = if (out) tr("New version", "Nova versão") else state.version, valueColor = if (out) p.accentText else p.muted,
        ) { onPage(SettingsPage.Updates) }
        Link(Glyph.Palette, tr("Theme", "Tema"), value = THEMES.firstOrNull { it.first == theme }?.second) { themes = true }
        Link(Glyph.Globe, tr("Language", "Idioma"), value = LANGUAGES.firstOrNull { it.first == state.settings.language }?.second) { language = true }
    }
    Card { Link(Glyph.LogOut, tr("Sign out", "Sair da conta"), color = p.danger, leads = false) { leaving = true } }
    if (themes) ThemeDialog(theme) { themes = false }
    if (language) LanguageDialog(state.settings.language) { language = false }
    if (leaving) SignOutDialog(s.name) { leaving = false }
}

/** Mentions, private messages and calls while away; and, only when something on the phone stops them, how to fix it. */
@Composable
private fun Notifications(activity: MainActivity) {
    val notify by Prefs.notify.collectAsState()
    // Looked at again on coming back from the system's settings.
    val resumed by activity.resumes.collectAsState()
    Toggle(
        tr("Notifications", "Notificações"), notify, icon = Glyph.Bell,
        info = tr(
            "Mentions, replies, private messages and calls, from every server you're signed in to, even with the app closed.",
            "Menções, respostas, mensagens privadas e chamadas, de todos os servidores em que você entrou, mesmo com o app fechado.",
        ),
    ) { Prefs.setNotify(it) }
    if (!notify) return
    val packageUri = Uri.parse("package:${activity.packageName}")
    val allowed = remember(resumed) { NotificationManagerCompat.from(activity).areNotificationsEnabled() }
    if (!allowed) {
        Fix(Glyph.BellOff, tr("Blocked by the phone", "Bloqueadas no celular"), tr("Allow", "Permitir")) {
            activity.startActivity(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, activity.packageName))
        }
    }
    val free = remember(resumed) { activity.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(activity.packageName) }
    if (!free) {
        Fix(Glyph.BatteryWarning, tr("Battery saving may delay them", "A economia de bateria pode atrasar"), tr("Allow", "Liberar")) {
            activity.startActivity(Intent(SystemSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri))
        }
    }
    // From Android 14 a call takes the whole screen (over the lock screen too) only if allowed;
    // without it, it rings as a notification at the top.
    val fullScreen = remember(resumed) { Ringer.canTakeScreen(activity) }
    if (!fullScreen && Build.VERSION.SDK_INT >= 34) {
        Fix(Glyph.Phone, tr("Calls don't fill the screen", "Chamadas sem tela cheia"), tr("Allow", "Permitir")) {
            activity.startActivity(Intent(SystemSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri))
        }
    }
}

@Composable
private fun VoicePage(st: Settings) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    Card {
        Level(tr("Microphone volume", "Volume do microfone"), st.micGain, 0..200) { Engine.send("settings", "micGain" to it) }
        Toggle(tr("Noise suppression", "Supressão de ruído"), st.noiseSuppression) { Engine.send("settings", "noiseSuppression" to it) }
        Toggle(
            tr("Echo cancellation", "Cancelamento de eco"), st.echoCancellation,
            info = tr("For the loudspeaker. With headphones you can turn it off.", "Para o alto-falante. Com fone, pode desligar."),
        ) { Engine.send("settings", "echoCancellation" to it) }
        Toggle(
            tr("Call sounds", "Sons da chamada"), st.voiceSounds,
            info = tr("When someone joins or leaves, and when you mute.", "Quando alguém entra ou sai, e quando você se muta."),
        ) { Engine.send("settings", "voiceSounds" to it) }
    }
    Card {
        Link(
            null, tr("Advanced", "Avançado"),
            trailing = if (advanced) Glyph.ChevronUp else Glyph.ChevronDown,
        ) { advanced = !advanced }
        AnimatedVisibility(advanced) {
            Column {
                Toggle(
                    tr("Neural suppressor", "Supressor neural"), st.neural, enabled = st.noiseSuppression,
                    info = tr("DeepFilterNet: removes more noise and uses more battery.", "DeepFilterNet: tira mais ruído e gasta mais bateria."),
                ) { Engine.send("settings", "neural" to it) }
                Toggle(
                    tr("Automatic gain", "Ganho automático"), st.autoGain,
                    info = tr("Keeps your voice at a steady volume.", "Mantém sua voz num volume constante."),
                ) { Engine.send("settings", "autoGain" to it) }
                Level(
                    tr("Noise gate", "Portão de ruído"), st.micSensitivity, 0..100,
                    info = tr("Cuts the microphone when the sound is quieter than this.", "Corta o microfone quando o som está mais baixo que isto."),
                    label = { if (it == 0) tr("off", "desligado") else "$it" },
                ) { Engine.send("settings", "micSensitivity" to it) }
                if (st.voiceSounds) Level(tr("Call sounds volume", "Volume dos sons"), st.soundVolume, 0..200) { Engine.send("settings", "soundVolume" to it) }
            }
        }
    }
}

@Composable
private fun PrivacyPage(activity: MainActivity, privates: Privates, s: SessionState) {
    val p = LocalPalette.current
    val st = s.private
    var changingPassword by remember { mutableStateOf(false) }
    Card { Lock(activity) }
    Card {
        Link(Glyph.Password, tr("Change password", "Trocar senha")) { changingPassword = true }
        when (st.state) {
            KeyState.Ready -> Link(
                Glyph.Key, tr("Recovery key", "Chave de recuperação"),
                value = if (st.needsBackup) tr("Not saved", "Não guardada") else null, valueColor = p.warning,
                info = tr("Opens your private messages on another device, or after reinstalling.", "Abre suas mensagens privadas em outro aparelho ou depois de reinstalar."),
            ) { privates.dialog = PrivateDialog.Recovery() }
            KeyState.Locked -> Link(Glyph.LockOpen, tr("Unlock private messages", "Desbloquear mensagens privadas"), color = p.accentText) { privates.dialog = PrivateDialog.Unlock }
            else -> {}
        }
    }
    if (st.blocked.isNotEmpty()) {
        Card {
            Label(tr("Blocked", "Bloqueados"), Modifier.padding(start = 16.dp, top = 14.dp, bottom = 2.dp), heading = true)
            for (id in st.blocked) {
                val u = s.user(id)
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(u?.name ?: "?", u?.avatarHash, size = 36.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(u?.name ?: "#$id", color = p.text, modifier = Modifier.weight(1f))
                    TextButton({ Engine.send("dmBlock", "userId" to id, "on" to false) }) { Text(tr("Unblock", "Desbloquear")) }
                }
            }
        }
    }
    if (changingPassword) ChangePassword { changingPassword = false }
}

/** The app lock (`AppLock`): on and off, and how long away before it asks again. */
@Composable
private fun Lock(activity: MainActivity) {
    val p = LocalPalette.current
    val lock by Prefs.lock.collectAsState()
    val after by Prefs.lockAfterSec.collectAsState()
    val resumed by activity.resumes.collectAsState()
    val can = remember(resumed) { AppLock.available(activity) }
    var busy by remember { mutableStateOf(false) }
    Toggle(
        tr("Lock the app", "Bloquear o app"), lock, enabled = (can || lock) && !busy, icon = Glyph.Fingerprint,
        // Why the switch can't be used stays in sight; there is nothing to look up otherwise.
        detail = if (!can && !lock) tr("Set up a screen lock on the phone first", "Antes, configure um bloqueio de tela no celular") else tr("Fingerprint, face or PIN", "Digital, rosto ou PIN"),
    ) { on ->
        if (on) {
            busy = true
            AppLock.enable(activity) { error ->
                busy = false
                if (error != null) Toast.makeText(activity, error, Toast.LENGTH_LONG).show()
                activity.applyPrivacy()
            }
        } else {
            AppLock.disable()
            activity.applyPrivacy()
        }
    }
    if (lock) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
            Label(tr("Ask again after", "Pedir de novo depois de"), Modifier.padding(top = 4.dp, bottom = 8.dp))
            Segmented(listOf(0 to tr("Right away", "Na hora"), 60 to "1 min", 300 to "5 min", 1800 to "30 min"), after) { Prefs.setLockAfter(it) }
        }
    }
}

@Composable
private fun UpdatesPage(activity: MainActivity, state: AppState) {
    var showNews by remember { mutableStateOf(false) }
    Card { UpdateStatus(activity, state) }
    Card {
        Toggle(tr("Look for updates by itself", "Procurar sozinho"), state.settings.checkUpdates) { Engine.send("settings", "checkUpdates" to it) }
        Link(Glyph.Sparkles, tr("What's new", "Novidades")) { showNews = true }
    }
    if (showNews) NewsDialog(News.upTo(), null) { showNews = false }
}

@Composable
private fun UpdateStatus(activity: MainActivity, state: AppState) {
    val p = LocalPalette.current
    val u by Updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    val check = { scope.launch { Updater.check(activity) }; Unit }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(36.dp)
            Spacer(Modifier.width(12.dp))
            Text("Ciranda", color = p.text, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(8.dp))
            Text(state.version, color = p.muted, style = MonoSmall)
        }
        val line = when (val st = u) {
            Updater.State.Idle -> null
            Updater.State.Checking -> tr("Looking…", "Procurando…")
            Updater.State.UpToDate -> tr("It's the latest.", "É a mais recente.")
            is Updater.State.Available -> tr("Version ${st.release.version} is out", "Versão ${st.release.version} disponível")
            is Updater.State.Downloading -> tr("Downloading…", "Baixando…")
            is Updater.State.Ready -> tr("Version ${st.release.version} downloaded", "Versão ${st.release.version} baixada")
            is Updater.State.Failed -> tr("Could not update: ${st.message}", "Não foi possível atualizar: ${st.message}")
        }
        line?.let {
            Text(
                it, color = if (u is Updater.State.Failed) p.danger else p.muted, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        (u as? Updater.State.Available)?.release?.notes?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        }
        (u as? Updater.State.Downloading)?.let { LinearProgressIndicator({ it.fraction }, Modifier.fillMaxWidth().padding(top = 12.dp), color = p.accent, trackColor = p.raised) }
        val full = Modifier.fillMaxWidth().padding(top = 14.dp).height(48.dp)
        when (val st = u) {
            is Updater.State.Available -> Button({ Updater.download(activity, st.release) }, full) { Text(tr("Update", "Atualizar")) }
            is Updater.State.Ready -> Button({ Updater.install(activity, st.file) }, full) { Text(tr("Install", "Instalar")) }
            is Updater.State.Failed -> Button({ st.release?.let { Updater.download(activity, it) } ?: check() }, full) { Text(tr("Try again", "Tentar de novo")) }
            Updater.State.Checking, is Updater.State.Downloading -> {}
            else -> Button(check, full, Kind.Standard) { Text(tr("Look for updates", "Procurar atualizações")) }
        }
    }
}

@Composable
private fun LanguageDialog(current: String, onClose: () -> Unit) {
    PickDialog(tr("Language", "Idioma"), LANGUAGES, current, onClose) { Engine.send("settings", "language" to it) }
}

/** The palettes, each shown by a sample of itself. */
@Composable
private fun ThemeDialog(current: String, onClose: () -> Unit) {
    val night = isSystemInDarkTheme()
    val ctx = LocalContext.current
    PickDialog(
        tr("Theme", "Tema"), THEMES, current, onClose,
        leading = { key ->
            val t = remember(key, night) { paletteOf(key, night, systemAccent(ctx, night)) }
            Row(
                Modifier.size(46.dp, 30.dp).clip(Radius.Inner).background(t.bg).border(1.dp, t.strong, Radius.Inner).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(t.accent))
                Box(Modifier.size(12.dp, 4.dp).clip(CircleShape).background(t.text))
            }
        },
    ) { Prefs.setTheme(it) }
}

/** One of several, picked in a dialog that closes with it. */
@Composable
private fun PickDialog(
    title: String, options: List<Pair<String, String>>, current: String, onClose: () -> Unit, leading: @Composable ((String) -> Unit)? = null, onPick: (String) -> Unit,
) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((value, name) in options) {
                    val on = value == current
                    Row(
                        Modifier.fillMaxWidth().clip(Radius.Inner).background(if (on) p.accentSoft else Color.Transparent).selectable(on, role = Role.RadioButton) {
                            onPick(value)
                            onClose()
                        }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        leading?.let {
                            it(value)
                            Spacer(Modifier.width(14.dp))
                        }
                        Text(name, color = if (on) p.accentText else p.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (on) Icon(Glyph.Check, null, Modifier.size(19.dp), tint = p.accentText)
                    }
                }
            }
        },
        confirmButton = { Button(onClose, kind = Kind.Standard) { Text(tr("Cancel", "Cancelar")) } },
    )
}

@Composable
private fun SignOutDialog(server: String, onClose: () -> Unit) {
    val p = LocalPalette.current
    var forget by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Sign out of $server?", "Sair de $server?")) },
        text = {
            Row(
                Modifier.fillMaxWidth().clip(Radius.Inner).toggleable(forget, role = Role.Checkbox) { forget = it }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(forget)
                Spacer(Modifier.width(12.dp))
                Text(tr("Also remove it from my servers", "Remover também dos meus servidores"), color = p.text)
            }
        },
        confirmButton = {
            Button({
                onClose()
                Engine.send("signOut", "forget" to forget)
            }, kind = Kind.Danger) { Text(tr("Sign out", "Sair")) }
        },
        dismissButton = { Button(onClose, kind = Kind.Standard) { Text(tr("Cancel", "Cancelar")) } },
    )
}

/** The account's password, changed: the current one, and the new one twice. */
@Composable
private fun ChangePassword(onClose: () -> Unit) {
    val p = LocalPalette.current
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        Engine.events.collect { e ->
            if (e is Event.PasswordChanged) {
                busy = false
                if (e.ok) {
                    Toast.makeText(ctx, tr("Password changed. Other devices were signed out.", "Senha trocada. Os outros aparelhos foram desconectados."), Toast.LENGTH_LONG).show()
                    onClose()
                } else {
                    error = e.error
                }
            }
        }
    }
    val problem = when {
        next.isNotEmpty() && next.length < 6 -> tr("Use at least 6 characters.", "Use pelo menos 6 caracteres.")
        again.isNotEmpty() && again != next -> tr("The new passwords don't match.", "As senhas novas não batem.")
        else -> null
    }
    val ready = current.isNotEmpty() && next.length >= 6 && again == next && !busy
    val submit = {
        if (ready) {
            busy = true
            error = null
            Engine.send("changePassword", "current" to current, "password" to next)
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(tr("Change password", "Trocar senha")) },
        text = {
            Column {
                val fields = listOf(
                    Triple(current, { v: String -> current = v }, tr("Current password", "Senha atual")),
                    Triple(next, { v: String -> next = v }, tr("New password", "Senha nova")),
                    Triple(again, { v: String -> again = v }, tr("New password again", "Senha nova de novo")),
                )
                for ((i, f) in fields.withIndex()) {
                    val (value, set, label) = f
                    val last = i == fields.lastIndex
                    PasswordField(
                        value, set, label,
                        Modifier.fillMaxWidth().padding(vertical = 6.dp).then(if (i == 0) Modifier.focusRequester(focus) else Modifier),
                        enabled = !busy,
                        isError = last && again.isNotEmpty() && again != next,
                        imeAction = if (last) ImeAction.Done else ImeAction.Next,
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                }
                (problem ?: error)?.let {
                    Text(
                        it, color = p.danger, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            Button(submit, enabled = ready) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = p.onAccent, strokeWidth = 2.dp) else Text(tr("Change", "Trocar"))
            }
        },
        dismissButton = { Button({ onClose() }, kind = Kind.Standard, enabled = !busy) { Text(tr("Cancel", "Cancelar")) } },
    )
}

/** Settings that belong together. */
@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(Radius.Card).background(p.surface).border(1.dp, p.border, Radius.Card).padding(vertical = 4.dp), content = content)
}

/** A setting's name, taking the room its row has left, with its ⓘ right beside it. */
@Composable
private fun RowScope.Titled(title: String, info: String?, color: Color, detail: String? = null) {
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, color = color, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodySmall) }
        }
        info?.let { InfoTip(title, it) }
    }
}

@Composable
private fun Toggle(
    title: String, on: Boolean, enabled: Boolean = true, icon: ImageVector? = null, detail: String? = null, info: String? = null, set: (Boolean) -> Unit,
) {
    val p = LocalPalette.current
    // The row is the switch, as one thing to a screen reader and one target to a thumb.
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = set).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Icon(it, null, Modifier.size(21.dp), tint = p.muted)
            Spacer(Modifier.width(14.dp))
        }
        Titled(title, info, if (enabled) p.text else p.muted, detail)
        Spacer(Modifier.width(12.dp))
        Switch(on, enabled)
    }
}

@Composable
private fun Level(title: String, value: Int, range: IntRange, info: String? = null, label: (Int) -> String = { "$it%" }, set: (Int) -> Unit) {
    val p = LocalPalette.current
    var drag by remember(value) { mutableStateOf<Float?>(null) }
    val shown = (drag ?: value.toFloat()).toInt()
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Titled(title, info, p.text)
            Text(label(shown), color = p.muted, style = MonoSmall)
        }
        Slider(
            drag ?: value.toFloat(), { drag = it },
            Modifier.semantics { contentDescription = title },
            valueRange = range.first.toFloat()..range.last.toFloat(), mark = 100f.takeIf { range.last > 100 },
            onValueChangeFinished = { drag?.let { set(it.toInt()) }; drag = null },
        )
    }
}

/** A row that opens something, with where it stands now at its end. */
@Composable
private fun Link(
    icon: ImageVector?, text: String, value: String? = null, info: String? = null, color: Color = LocalPalette.current.text,
    valueColor: Color = LocalPalette.current.muted, leads: Boolean = true, trailing: ImageVector = Glyph.ChevronRight, onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Icon(it, null, Modifier.size(21.dp), tint = if (color == p.text) p.muted else color)
            Spacer(Modifier.width(14.dp))
        }
        Titled(text, info, color)
        value?.let { Text(it, color = valueColor, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.padding(start = 12.dp)) }
        if (leads) {
            Spacer(Modifier.width(6.dp))
            Icon(trailing, null, Modifier.size(18.dp), tint = p.faint)
        }
    }
}

/** Something on the phone in the way, and the button that takes you to where it is changed. */
@Composable
private fun Fix(icon: ImageVector, text: String, action: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp).fillMaxWidth().clip(Radius.Control).background(p.tint(p.warning))
            .border(1.dp, p.warning.copy(alpha = 0.4f), Radius.Control).heightIn(min = 48.dp).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = p.warning)
        Spacer(Modifier.width(12.dp))
        Text(text, color = p.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        TextButton(onClick) { Text(action) }
    }
}
