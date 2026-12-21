package app.meuiptv.tv.ui.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.meuiptv.core.source.SourceConfig
import app.meuiptv.tv.net.LanConfigServer
import app.meuiptv.tv.net.LanConfigServer.Status
import app.meuiptv.tv.ui.components.PillButton
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay

/**
 * "Enviar lista pelo celular ou computador": a TV mostra um endereço curto (meuiptv.local:8080),
 * o IP como alternativa e um QR code para a câmera do celular. Recebeu → salva e fecha.
 */
@Composable
fun SendFromPhoneScreen(currentEpg: List<String>, onReceived: (SourceConfig) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val server = remember { LanConfigServer(context, currentEpg) }
    DisposableEffect(server) {
        server.start()
        onDispose { server.stop() }
    }
    val status by server.status.collectAsStateWithLifecycle()
    // O endereço continua na tela enquanto recebe e depois de receber.
    var ready by remember { mutableStateOf<Status.Ready?>(null) }
    LaunchedEffect(status) { (status as? Status.Ready)?.let { ready = it } }

    LaunchedEffect(status) {
        val s = status
        if (s is Status.Received) {
            onReceived(s.config)
            delay(2200) // tempo de ler "Lista recebida"
            onClose()
        }
    }

    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Tokens.Bg).padding(horizontal = 96.dp, vertical = 56.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 48.dp)) {
                Text("Enviar lista pelo celular\nou computador", style = Type.Title.copy(fontSize = 30.sp, lineHeight = 36.sp))
                Spacer(Modifier.height(22.dp))
                Step("1", "Conecte o celular ou o computador no mesmo Wi-Fi da TV.")
                Step("2", "Abra o navegador e digite:")
                val shown = ready
                when (val s = status) {
                    is Status.Failed -> Text(s.message, style = Type.Body.copy(color = Tokens.Error), modifier = Modifier.padding(start = 34.dp, top = 6.dp))
                    else -> if (shown != null) Address(shown) else Text("Preparando…", style = Type.Body.copy(color = Tokens.TextSecondary), modifier = Modifier.padding(start = 34.dp, top = 6.dp))
                }
                Spacer(Modifier.height(14.dp))
                Step("3", "Cole o link da lista, escolha o arquivo, cole o texto ou preencha o login Xtream, e toque em Enviar.")
                Spacer(Modifier.height(26.dp))
                StatusLine(status)
                Spacer(Modifier.height(26.dp))
                PillButton("Fechar", onClose, Modifier.focusRequester(close))
            }
            val qr = ready
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(236.dp).background(Color.White, RoundedCornerShape(20.dp)).padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qr != null) QrCode("http://${qr.ip}:${qr.port}", 200.dp)
                }
                Spacer(Modifier.height(12.dp))
                Text("No celular, aponte a câmera", style = Type.Caption)
            }
        }
    }
}

@Composable
private fun Step(n: String, text: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(22.dp).background(Tokens.GlassHi, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Text(n, style = Type.Small.copy(color = Tokens.TextPrimary, fontSize = 12.sp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = Type.Body.copy(color = Tokens.TextPrimary))
    }
}

@Composable
private fun Address(s: Status.Ready) {
    Column(Modifier.padding(start = 34.dp, top = 6.dp)) {
        // Emulador: a rede dele (10.0.2.x) é isolada; o PC só chega pela porta redirecionada (adb forward).
        if (s.ip.startsWith("10.0.2.")) {
            Text("localhost:" + s.port, style = Type.Display.copy(fontSize = 34.sp))
            Spacer(Modifier.height(4.dp))
            Text("Emulador: abra no navegador do PC (o script de instalação já redireciona a porta)", style = Type.Body.copy(color = Tokens.TextSecondary))
            return@Column
        }
        val main = (s.host ?: s.ip) + ":" + s.port
        Text(main, style = Type.Display.copy(fontSize = 34.sp))
        if (s.host != null) {
            Spacer(Modifier.height(4.dp))
            Text("Se não abrir, use ${s.ip}:${s.port}", style = Type.Body.copy(color = Tokens.TextSecondary))
        }
    }
}

@Composable
private fun StatusLine(status: Status) {
    val (text, color) = when (status) {
        is Status.Receiving -> "Recebendo… %.1f MB".format(status.bytes / 1_048_576.0) to Tokens.TextPrimary
        is Status.Received -> "${status.description}. Carregando a lista…" to Tokens.Live
        is Status.Ready -> "Esperando o envio…" to Tokens.TextSecondary
        else -> "" to Tokens.TextSecondary
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (text.isNotEmpty()) Box(Modifier.size(9.dp).background(color, RoundedCornerShape(5.dp)))
        Spacer(Modifier.width(10.dp))
        Text(text, style = Type.Body.copy(color = color))
    }
}

@Composable
private fun QrCode(text: String, size: Dp) {
    val matrix: BitMatrix = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    }
    Canvas(Modifier.size(size)) {
        val cell = this.size.width / matrix.width
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
