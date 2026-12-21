package app.meuiptv.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import app.meuiptv.tv.ui.theme.Motion
import kotlin.math.absoluteValue

/**
 * Fundo ambiente: a tela toma a cor do item em foco (efeito principal do visual).
 * Só desenha gradientes e anima a cor: nada é recomposto, só redesenhado.
 */
@Stable
class AmbientState {
    var seed by mutableStateOf(Color(0xFF2A3A6A))
        private set

    fun set(color: Color) { seed = color }
}

val LocalAmbient = staticCompositionLocalOf { AmbientState() }

/** Cor estável a partir de um texto (nome do canal). Depois: cor dominante do pôster/logo. */
fun seedColor(key: String): Color = Color.hsv((key.hashCode().absoluteValue % 360).toFloat(), 0.62f, 0.62f)

/** O fundo é pintado em 1/8 da resolução e esticado: gradiente suave não perde nada, e a GPU da TV pinta 1 camada em vez de 5. */
private const val SCALE = 8

@Composable
fun AmbientBackground(state: AmbientState, modifier: Modifier = Modifier) {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(state.seed.toArgb(), it) }
    val spec = tween<Color>(Motion.Ambient, easing = Motion.Ease)
    val main by animateColorAsState(state.seed, spec, label = "ambMain")
    val second by animateColorAsState(Color.hsv((hsv[0] + 140f) % 360f, 0.7f, 0.34f), spec, label = "ambSecond")

    Box(
        modifier.fillMaxSize().drawWithCache {
            val w = (size.width / SCALE).toInt().coerceAtLeast(1)
            val h = (size.height / SCALE).toInt().coerceAtLeast(1)
            val bitmap = ImageBitmap(w, h)
            val canvas = androidx.compose.ui.graphics.Canvas(bitmap)
            val scope = CanvasDrawScope()
            val small = Size(w.toFloat(), h.toFloat())
            // Lido aqui dentro: só a cor animada invalida o cache, e o redesenho é de um bitmap minúsculo.
            scope.draw(Density(1f), LayoutDirection.Ltr, canvas, small) { paintAmbient(main, second) }
            onDrawBehind {
                drawImage(
                    bitmap, srcOffset = IntOffset.Zero, srcSize = IntSize(w, h),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low,
                )
            }
        }
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintAmbient(main: Color, second: Color) {
    val w = size.width
    val h = size.height
    drawRect(Color.Black)
    drawRect(Brush.verticalGradient(0f to second.copy(alpha = 0.35f), 0.75f to Color.Black))
    drawRect(Brush.radialGradient(listOf(main.copy(alpha = 0.95f), Color.Transparent), Offset(w * 0.78f, h * 0.16f), w * 0.5f))
    drawRect(Brush.radialGradient(listOf(second.copy(alpha = 0.8f), Color.Transparent), Offset(w * 0.18f, 0f), w * 0.42f))
    // Sombra para o texto ler bem: escurece à esquerda e embaixo.
    drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.72f), 0.55f to Color.Black.copy(alpha = 0.25f), 0.8f to Color.Transparent))
    drawRect(Brush.verticalGradient(0.38f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f)))
}
