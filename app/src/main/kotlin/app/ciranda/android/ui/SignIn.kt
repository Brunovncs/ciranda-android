package app.ciranda.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.ciranda.android.AppState
import app.ciranda.android.Engine
import app.ciranda.android.Phase

@Composable
fun SignInScreen(state: AppState) {
    val p = LocalPalette.current
    // Started from what the engine keeps of the form, so a sign-in that failed while this screen
    // was away (a kept one, from the list) comes back with everything but the account's password.
    var server by rememberSaveable { mutableStateOf(state.formServer) }
    var serverPassword by rememberSaveable { mutableStateOf(state.formServerPassword) }
    var nickname by rememberSaveable { mutableStateOf(state.formNickname) }
    var password by rememberSaveable { mutableStateOf("") }
    var register by rememberSaveable { mutableStateOf(state.formRegister) }
    var showServerPassword by rememberSaveable { mutableStateOf(state.formServerPassword.isNotEmpty() || state.needsServerPassword) }
    // With servers already here, one of them is what is wanted most of the time: the form waits behind a button.
    val saved = state.saved.filter { it.signedIn }
    var another by rememberSaveable { mutableStateOf(false) }
    val form = saved.isEmpty() || another || state.formInvite != null || state.signInError != null || state.phase == Phase.SigningIn && state.signInViaForm
    var forgot by remember { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }
    // The engine fills the form from a saved server; it takes over until the user types.
    var seeded by remember { mutableStateOf(false) }
    LaunchedEffect(state.formServer, state.formNickname) {
        if (!seeded || server.isEmpty()) {
            if (state.formServer.isNotEmpty()) server = state.formServer
            if (state.formNickname.isNotEmpty()) nickname = state.formNickname
            seeded = true
        }
    }
    LaunchedEffect(state.needsServerPassword) { if (state.needsServerPassword) showServerPassword = true }
    // A new invite link fills everything in but the account; one already in the fields is not
    // filled in again over what was typed since.
    var seenSeq by rememberSaveable { mutableStateOf(state.formSeq) }
    LaunchedEffect(state.formSeq) {
        if (state.formSeq != seenSeq) {
            seenSeq = state.formSeq
            server = state.formServer
            serverPassword = state.formServerPassword
            showServerPassword = state.formServerPassword.isNotEmpty()
            nickname = state.formNickname
            password = ""
            register = state.formRegister
            seeded = true
        }
    }
    // A wrong password empties that field alone, ready for another try.
    LaunchedEffect(state.signInFailures) {
        if (state.signInFailures > 0 && state.wrongPassword) {
            password = ""
            try {
                passwordFocus.requestFocus()
            } catch (_: IllegalStateException) {
            }
        }
    }
    val busy = state.phase == Phase.SigningIn
    val submit = {
        Engine.send(
            "signIn", "server" to server, "serverPassword" to serverPassword, "nickname" to nickname,
            "password" to password, "register" to register,
        )
    }

    Box(Modifier.fillMaxSize().glow().systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)
                .clip(RoundedCornerShape(22.dp)).background(p.surface).border(1.dp, p.border, RoundedCornerShape(22.dp)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BrandMark(42.dp)
                Spacer(Modifier.width(14.dp))
                Text("Ciranda", style = MaterialTheme.typography.headlineMedium, color = p.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                Text("v${state.version}", color = p.faint, style = MonoSmall)
            }
            Spacer(Modifier.height(22.dp))

            state.formInvite?.let { place ->
                Column(
                    Modifier.fillMaxWidth().clip(Radius.Control).background(p.accentSoft).border(1.dp, p.accent.copy(alpha = 0.4f), Radius.Control).padding(14.dp),
                ) {
                    Text(tr("You were invited to", "Você foi convidado para"), color = p.muted, style = MaterialTheme.typography.bodySmall)
                    Text(place, color = p.text, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(16.dp))
            }

            if (saved.isNotEmpty()) {
                Label(tr("Your servers", "Seus servidores"), Modifier.fillMaxWidth().padding(bottom = 8.dp), heading = true)
                for (s in saved) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp).alpha(if (busy) 0.5f else 1f).clip(Radius.Card).background(p.layer).border(1.dp, p.border, Radius.Card)
                            .clickable(enabled = !busy, role = Role.Button) { Engine.send("resume", "url" to s.url, "username" to s.username) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ServerTile(s.name.ifEmpty { s.host }, null, 40.dp, on = false)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name.ifEmpty { s.host }, color = p.text, style = MaterialTheme.typography.titleSmall)
                            Text("${s.username} · ${s.host}", color = p.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Glyph.ChevronRight, null, Modifier.size(19.dp), tint = p.faint)
                    }
                }
                Spacer(Modifier.height(20.dp))
                if (!form) {
                    Button({ another = true }, Modifier.fillMaxWidth().height(50.dp), Kind.Standard) {
                        Text(tr("Another server", "Outro servidor"))
                    }
                } else {
                    HorizontalDivider(Modifier.padding(bottom = 20.dp), color = p.border)
                }
            }
            if (!form) return@Column

            Field(
                server, { server = it }, tr("Server address", "Endereço do servidor"), Modifier.fillMaxWidth(), "bloquinho.duckdns.org:8444",
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            )
            if (showServerPassword) {
                Spacer(Modifier.height(14.dp))
                PasswordField(serverPassword, { serverPassword = it }, tr("Server password", "Senha do servidor"), Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))
            Field(
                nickname, { nickname = it }, tr("Your name", "Seu nome"), Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(14.dp))
            PasswordField(
                password, { password = it }, tr("Password", "Senha"), Modifier.fillMaxWidth().focusRequester(passwordFocus),
                isError = state.wrongPassword && state.signInError != null && password.isEmpty(),
                imeAction = ImeAction.Go,
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { if (!busy) submit() }),
            )
            state.signInError?.let {
                Text(
                    it, color = p.danger, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Spacer(Modifier.height(16.dp))
            Button({ if (!busy) submit() }, Modifier.fillMaxWidth().height(50.dp)) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp).semantics { contentDescription = tr("Signing in…", "Entrando…") },
                        strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(if (register) tr("Create account", "Criar conta") else tr("Sign in", "Entrar"))
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton({ register = !register }, enabled = !busy) {
                Text(if (register) tr("I already have an account", "Já tenho conta") else tr("Create an account", "Criar uma conta"))
            }
            if (!register) TextButton({ forgot = true }) { Text(tr("Forgot your password?", "Esqueceu a senha?"), color = p.muted) }
        }
    }
    if (forgot) {
        val place = state.formInvite ?: server.ifBlank { tr("the server", "o servidor") }
        AlertDialog(
            onDismissRequest = { forgot = false },
            confirmButton = { Button({ forgot = false }) { Text("OK") } },
            title = { Text(tr("Forgot your password?", "Esqueceu a senha?")) },
            text = {
                Text(
                    tr(
                        "Ask whoever runs $place to set a new one for you in the server's panel.",
                        "Peça para quem cuida de $place definir uma nova no painel do servidor.",
                    ),
                )
            },
        )
    }
}
