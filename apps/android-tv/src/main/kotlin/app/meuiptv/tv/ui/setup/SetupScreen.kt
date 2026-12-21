package app.meuiptv.tv.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import app.meuiptv.core.source.SourceConfig
import app.meuiptv.core.source.XtreamLink
import app.meuiptv.tv.BuildConfig
import app.meuiptv.tv.ui.components.PillButton
import app.meuiptv.tv.ui.components.TvTextField
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type

/**
 * Fonte da lista: link M3U ou login Xtream (servidor + usuário + senha).
 * Um link M3U de painel Xtream (get.php?username=…) é reconhecido e vira login Xtream,
 * que traz pôster, sinopse e temporadas.
 */
@Composable
fun SetupScreen(
    current: SourceConfig?,
    canCancel: Boolean,
    onSave: (SourceConfig) -> Unit,
    onCancel: () -> Unit,
    onSendFromPhone: (() -> Unit)? = null,
) {
    val m3u = current as? SourceConfig.M3u
    val xt = current as? SourceConfig.Xtream
    val sentFile = m3u?.url?.startsWith("file://") == true
    var xtreamMode by remember { mutableStateOf(xt != null) }

    // Lista enviada pela rede: não mostrar o caminho interno do arquivo.
    var url by remember { mutableStateOf(if (sentFile) "" else m3u?.url ?: if (current == null) BuildConfig.DEV_TEST_PLAYLIST else "") }
    var epg by remember { mutableStateOf(m3u?.epgUrls?.joinToString(", ") ?: if (current == null) BuildConfig.DEV_TEST_EPG else "") }
    var server by remember { mutableStateOf(xt?.server.orEmpty()) }
    var user by remember { mutableStateOf(xt?.user.orEmpty()) }
    var pass by remember { mutableStateOf(xt?.pass.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val saveFocus = remember { FocusRequester() }
    val detected = if (xtreamMode) null else XtreamLink.parse(url)

    fun saveM3u(plain: Boolean) {
        val u = url.trim()
        if (u.isEmpty() && sentFile) { onSave(m3u!!); return } // mantém a lista enviada
        val ok = when (val c = app.meuiptv.core.source.SourceUrl.check(u)) {
            is app.meuiptv.core.source.SourceUrl.Check.Invalid -> { error = c.reason; return }
            is app.meuiptv.core.source.SourceUrl.Check.Ok -> c.url
        }
        if (!plain && detected != null) { onSave(detected); return }
        onSave(SourceConfig.M3u(ok, epg.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }))
    }

    fun saveXtream() {
        when {
            server.isBlank() -> error = "Informe o endereço do servidor (ex.: http://servidor.com:8080)."
            user.isBlank() || pass.isBlank() -> error = "Informe usuário e senha."
            else -> onSave(SourceConfig.Xtream(server.trim(), user.trim(), pass))
        }
    }

    Column(
        Modifier.fillMaxSize().background(Tokens.Bg).padding(horizontal = 160.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Fonte da lista", style = Type.Title)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("Lista M3U", selected = !xtreamMode) { xtreamMode = false; error = null }
            ModeChip("Login Xtream", selected = xtreamMode) { xtreamMode = true; error = null }
        }
        Spacer(Modifier.height(18.dp))

        if (!xtreamMode) {
            Text(
                if (sentFile) "Hoje a TV usa uma lista enviada pela rede. Para trocar, informe um link ou envie outra pelo celular."
                else "Cole a URL da lista M3U. O guia de programação é opcional: se a lista indicar um, ele é usado.",
                style = Type.Caption,
            )
            Spacer(Modifier.height(12.dp))
            Text("Lista M3U", style = Type.Caption)
            Spacer(Modifier.height(6.dp))
            TvTextField(url, { url = it; error = null }, "http://servidor/lista.m3u", Modifier.fillMaxWidth())
            if (detected != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Este link é de um servidor Xtream. Ao salvar, o app entra com esse login e traz pôster, sinopse e temporadas.",
                    style = Type.Body.copy(color = Tokens.Live),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("Programação XMLTV (opcional, separe várias por vírgula)", style = Type.Caption)
            Spacer(Modifier.height(6.dp))
            // ↓ do último campo vai para o botão de salvar (a busca geométrica caía em outro botão).
            TvTextField(epg, { epg = it }, "http://servidor/epg.xml.gz", Modifier.fillMaxWidth().focusProperties { down = saveFocus })
        } else {
            Text(
                "Os dados vêm do seu provedor (às vezes chamados de \"DNS\" ou \"URL\" do XCIPTV ou do Smarters). Ficam só nesta TV, criptografados.",
                style = Type.Caption,
            )
            Spacer(Modifier.height(12.dp))
            Text("Servidor", style = Type.Caption)
            Spacer(Modifier.height(6.dp))
            TvTextField(server, { server = it; error = null }, "http://servidor.com:8080", Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Gap)) {
                Column(Modifier.weight(1f)) {
                    Text("Usuário", style = Type.Caption)
                    Spacer(Modifier.height(6.dp))
                    TvTextField(user, { user = it; error = null }, "usuário", Modifier.fillMaxWidth().focusProperties { down = saveFocus }, keyboardType = KeyboardType.Text)
                }
                Column(Modifier.weight(1f)) {
                    Text("Senha", style = Type.Caption)
                    Spacer(Modifier.height(6.dp))
                    TvTextField(pass, { pass = it; error = null }, "senha", Modifier.fillMaxWidth().focusProperties { down = saveFocus }, secret = true)
                }
            }
        }

        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = Type.Body.copy(color = Tokens.Error))
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.Gap), verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                if (xtreamMode) "Entrar e carregar" else "Salvar e carregar",
                { if (xtreamMode) saveXtream() else saveM3u(plain = false) },
                Modifier.focusRequester(saveFocus).widthIn(min = 200.dp),
            )
            if (detected != null) PillButton("Usar como M3U simples", { saveM3u(plain = true) })
            onSendFromPhone?.let { PillButton("Enviar pelo celular", it) }
            if (canCancel) PillButton("Cancelar", onCancel)
        }
    }
    // Foco inicial no botão: um campo focado abriria o teclado sozinho.
    LaunchedEffect(Unit) { saveFocus.requestFocus() }
}

/** Escolha do modo, só com OK (trocar ao focar mudaria o modo ao subir de um campo). */
@Composable
private fun ModeChip(label: String, selected: Boolean, onSelect: () -> Unit) {
    PillButton((if (selected) "●  " else "○  ") + label, onSelect, Modifier.width(180.dp))
}
