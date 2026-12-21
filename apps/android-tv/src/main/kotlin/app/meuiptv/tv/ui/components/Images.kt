package app.meuiptv.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Dimension
import coil3.size.Size
import coil3.size.pxOrElse
import coil3.transform.Transformation
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Esmaece a imagem para a esquerda e para baixo (o destaque se funde com o fundo).
 * Feito UMA vez, na própria imagem, quando ela chega: na tela vira um desenho simples, sem camada extra a cada quadro.
 */
class FadeEdgesTransformation : Transformation() {
    override val cacheKey: String = "fadeEdges-v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = size.width.pxOrElse { input.width }.coerceAtLeast(1)
        val h = size.height.pxOrElse { input.height }.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        // Corta no meio na proporção do espaço (como ContentScale.Crop), para a máscara bater com o que aparece.
        val scale = maxOf(w.toFloat() / input.width, h.toFloat() / input.height)
        val srcW = (w / scale).toInt().coerceIn(1, input.width)
        val srcH = (h / scale).toInt().coerceIn(1, input.height)
        val left = (input.width - srcW) / 2
        val top = (input.height - srcH) / 2
        canvas.drawBitmap(input, Rect(left, top, left + srcW, top + srcH), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))

        val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        mask.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0x00000000, 0xBF000000.toInt(), 0xFF000000.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mask)
        mask.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xFF000000.toInt(), 0xB3000000.toInt(), 0x00000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mask)
        return out
    }
}

/** Arte grande esmaecida nas bordas (destaque do topo e detalhe). */
@Composable
fun FadedArt(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context).data(url).transformations(FadeEdgesTransformation()).build()
    }
    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

/**
 * Baixa e decodifica as imagens já no tamanho do card, antes de a tela aparecer (como o carregamento da Apple):
 * quando o foco chega, a imagem já está na memória e só é desenhada. Desiste depois de [timeoutMs].
 */
suspend fun prefetchImages(context: Context, urls: List<String>, widthPx: Int, heightPx: Int, timeoutMs: Long) {
    if (urls.isEmpty()) return
    val loader = SingletonImageLoader.get(context)
    withTimeoutOrNull(timeoutMs) {
        coroutineScope {
            urls.distinct().map { url ->
                async {
                    runCatching {
                        loader.execute(
                            ImageRequest.Builder(context).data(url)
                                .size(Size(Dimension(widthPx), Dimension(heightPx)))
                                .build()
                        )
                    }
                }
            }.awaitAll()
        }
    }
}
