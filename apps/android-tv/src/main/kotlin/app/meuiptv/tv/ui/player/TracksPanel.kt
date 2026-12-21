package app.meuiptv.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.tv.player.MediaTracks
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type

/**
 * Painel de áudio e legendas, como o que desce do topo na Apple TV: duas colunas, a faixa em uso com ✓.
 * ←/→ trocam de coluna, ↑/↓ andam na lista, OK escolhe (o painel fica aberto para conferir), Voltar fecha.
 */
@Composable
fun TracksPanel(tracks: MediaTracks, onAudio: (String) -> Unit, onSubtitle: (String?) -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    Column(
        Modifier
            .padding(top = 28.dp, start = Tokens.SafeH, end = Tokens.SafeH)
            .fillMaxWidth()
            .background(Color(0xE6202024), RoundedCornerShape(22.dp))
            .padding(horizontal = 26.dp, vertical = 20.dp)
            .focusGroup(),
    ) {
        if (!tracks.hasChoices) {
            Text("Áudio e legendas", style = Type.Headline)
            Spacer(Modifier.height(6.dp))
            Text(
                if (tracks.audio.isEmpty()) "Ainda carregando as faixas deste vídeo…"
                else "Este vídeo tem um áudio só e nenhuma legenda.",
                style = Type.Body.copy(color = Tokens.TextSecondary),
            )
            // Sem nada focável, o foco precisa de um lugar: um "OK" para fechar.
            Spacer(Modifier.height(14.dp))
            Option("Entendi", null, selected = false, onClick = onClose, modifier = Modifier.width(160.dp).focusRequester(first))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Section("Áudio", Modifier.weight(1f)) {
                    items(tracks.audio, key = { it.id }) { t ->
                        Option(t.label, t.detail, t.selected, onClick = { onAudio(t.id) },
                            modifier = if (t == tracks.audio.firstOrNull { it.selected } ?: tracks.audio.first()) Modifier.focusRequester(first) else Modifier)
                    }
                    if (tracks.audio.isEmpty()) item { Empty("Sem faixas de áudio") }
                }
                Section("Legendas", Modifier.weight(1f)) {
                    item(key = "off") {
                        Option("Desligadas", null, tracks.subtitlesOff, onClick = { onSubtitle(null) },
                            modifier = if (tracks.audio.isEmpty()) Modifier.focusRequester(first) else Modifier)
                    }
                    items(tracks.subtitles, key = { it.id }) { t ->
                        Option(t.label, t.detail, t.selected, onClick = { onSubtitle(t.id) })
                    }
                    if (tracks.subtitles.isEmpty()) item { Empty("Este vídeo não tem legendas") }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
private fun Section(title: String, modifier: Modifier, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(modifier) {
        Text(title, style = Type.RowTitle.copy(color = Tokens.TextSecondary))
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.heightIn(max = 250.dp).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
private fun Option(label: String, detail: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(44.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Tokens.TextPrimary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
            pressedContainerColor = Color(0xFFD0D0D4), pressedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(24.dp)) {
                if (selected) Text("✓", style = Type.Body.copy(fontWeight = FontWeight.Bold, color = Color.Unspecified))
            }
            Text(label, style = Type.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.Unspecified),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (detail != null) {
                Text("  $detail", style = Type.Small.copy(color = Color.Unspecified), maxLines = 1, modifier = Modifier.padding(start = 2.dp))
            }
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = Type.Small.copy(color = Tokens.TextTertiary), modifier = Modifier.padding(start = 38.dp, top = 12.dp))
}
