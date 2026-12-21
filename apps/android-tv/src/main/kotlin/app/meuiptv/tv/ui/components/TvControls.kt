package app.meuiptv.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type

/**
 * Campo de texto para controle remoto.
 * - Passar o foco pelo campo NÃO abre o teclado: ele é só uma caixa focável. OK entra na edição.
 * - Editando, as setas SEMPRE saem do campo (senão ← → só andam o cursor e o foco fica preso).
 * - focusProperties passados em [modifier] (ex.: down = …) valem também para sair da edição.
 */
@Composable
fun TvTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Uri,
    onDone: () -> Unit = {},
    /** Senha: mostra pontos (e o teclado não sugere nem memoriza). */
    secret: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val outer = remember { FocusRequester() }
    val inner = remember { FocusRequester() }
    LaunchedEffect(editing) { if (editing) runCatching { inner.requestFocus() } }

    /** Sai da edição pela caixa, para a direção respeitar os focusProperties dela. */
    fun leave(dir: FocusDirection?) {
        editing = false
        runCatching { outer.requestFocus() }
        if (dir != null) focusManager.moveFocus(dir)
    }

    Box(
        modifier
            .focusRequester(outer)
            .onFocusChanged { focused = it.hasFocus }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (e.type == KeyEventType.KeyUp && ok && !editing) { editing = true; true } else false
            }
            .focusable()
            .background(if (focused) Tokens.Focus else Tokens.Surface, Tokens.RadiusS)
            .border(1.dp, Color.White.copy(alpha = 0.08f), Tokens.RadiusS)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = Type.Body.copy(color = if (focused) Tokens.OnFocus else Tokens.TextPrimary),
            cursorBrush = SolidColor(if (editing) Tokens.OnFocus else Color.Transparent),
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardActions = KeyboardActions(onDone = { leave(FocusDirection.Down); onDone() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(inner)
                // Fora da edição o campo nem recebe foco: é isso que impede o teclado de abrir sozinho.
                .focusProperties { canFocus = editing }
                .onFocusChanged { if (!it.isFocused && editing) editing = false }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val dir = when (e.key) {
                        Key.DirectionRight -> FocusDirection.Right
                        Key.DirectionLeft -> FocusDirection.Left
                        Key.DirectionDown -> FocusDirection.Down
                        Key.DirectionUp -> FocusDirection.Up
                        else -> return@onPreviewKeyEvent false
                    }
                    leave(dir)
                    true
                },
            decorationBox = { field ->
                Box {
                    if (value.isEmpty()) Text(placeholder, style = Type.Body.copy(color = Tokens.TextSecondary))
                    field()
                }
            },
        )
    }
}

/** Botão em pílula: branco com texto preto quando focado. */
@Composable
fun PillButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(Tokens.RadiusS),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Tokens.Surface, contentColor = Tokens.TextPrimary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(label, style = Type.Body, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    }
}

/** Barra de progresso fina (programa atual). */
@Composable
fun ProgressLine(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(modifier.height(height).fillMaxWidth().background(Color.White.copy(alpha = 0.15f), Tokens.RadiusS)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(color, Tokens.RadiusS))
    }
}
