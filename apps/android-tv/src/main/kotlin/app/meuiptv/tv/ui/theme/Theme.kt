package app.meuiptv.tv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Tokens do design system (estilo tvOS). Base 1920×1080 = 960×540 dp.
 * Referência visual: `3 - Referencias/prototipo-ui-tv/index.html` (px do protótipo ÷ 2 = dp).
 */
object Tokens {
    // Cores neutras + um único acento verde
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF1C1D21)
    val Glass = Color(0x8C1E1E22) // vidro fosco sem blur (o blur de fundo não existe no Compose)
    val GlassHi = Color(0x1FFFFFFF)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0x9EEBEBF5)
    val TextTertiary = Color(0x61EBEBF5)
    val Focus = Color(0xFFFFFFFF)
    val OnFocus = Color(0xFF000000)
    val Live = Color(0xFF30D158)
    val Star = Color(0xFFFFD60A)
    val Error = Color(0xFFFF6B6B)

    // Espaços e áreas seguras (overscan)
    val SafeH = 48.dp
    val SafeV = 27.dp
    val Gap = 12.dp
    /** Topo do conteúdo, abaixo da barra de abas. */
    val ContentTop = 84.dp

    // Raios
    val RadiusS = RoundedCornerShape(10.dp)
    val RadiusM = RoundedCornerShape(16.dp)
    val RadiusL = RoundedCornerShape(24.dp)

    // Foco
    const val FocusScaleRow = 1.03f
    const val FocusScalePoster = 1.1f
}

/** Movimento: curto e só em escala/alpha/translação. */
object Motion {
    val Ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    const val Fast = 150
    const val Base = 250
    const val Slow = 380
    const val Ambient = 900
}

object Type {
    val Display = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Tokens.TextPrimary, letterSpacing = (-0.01).em)
    val Big = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 21.sp)
    val Title = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Tokens.TextPrimary)
    val Headline = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Tokens.TextPrimary)
    val Tab = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    val RowTitle = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
    val Category = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    val Body = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)
    val Small = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val Overline = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.04.em)
    val Caption = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Tokens.TextSecondary)
    val Clock = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Tokens.TextSecondary)
}

@Composable
fun MeuIptvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Tokens.Focus,
            onPrimary = Tokens.OnFocus,
            background = Tokens.Bg,
            surface = Tokens.Surface,
            onSurface = Tokens.TextPrimary,
            error = Tokens.Error,
        ),
        content = content,
    )
}
