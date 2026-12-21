package app.meuiptv.tv.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.meuiptv.tv.ui.theme.Motion

/**
 * Foco tvOS: o item focado fica numa posição fixa da lista (fração da altura/largura)
 * e o conteúdo rola por baixo dele, com a curva do design system.
 */
@OptIn(ExperimentalFoundationApi::class)
class PivotBringIntoViewSpec(private val fraction: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(Motion.Slow, easing = Motion.Ease)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - containerSize * fraction
}

/** Prateleira horizontal: o card focado fica sempre na margem esquerda e a fila corre por baixo (tvOS). */
@OptIn(ExperimentalFoundationApi::class)
class StartBringIntoViewSpec(private val startPx: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(Motion.Slow, easing = Motion.Ease)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - startPx
}

/** Avisa quando o nó entra e sai da composição (para saber se um FocusRequester está ligado). */
fun Modifier.trackAttach(onChange: (Boolean) -> Unit): Modifier = composed {
    DisposableEffect(Unit) { onChange(true); onDispose { onChange(false) } }
    this
}

/** Some com o conteúdo nas bordas de cima e de baixo de uma lista (máscara, sem cobrir o fundo). */
fun Modifier.fadingEdges(top: Dp = 60.dp, bottom: Dp = 50.dp): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val t = (top.toPx() / size.height).coerceIn(0f, 0.5f)
        val b = 1f - (bottom.toPx() / size.height).coerceIn(0f, 0.5f)
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, t to Color.Black, b to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
