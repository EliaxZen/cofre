package io.github.eliaxzen.cofre.ui.components

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreTheme

/** Called on every edit: IME input never reaches Activity.dispatchTouchEvent, so typing must reset the inactivity timer. */
val LocalOnUserInteraction = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Text field with floating label. `secret` fields are masked, keep the reveal toggle in plain
 * `remember` (never saveable), disable autocorrect and ask the IME not to learn from input.
 * Callers must not put secret values in rememberSaveable either.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CofreTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    secret: Boolean,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true, // false: multi-line (notes); newlines are kept in the value
) {
    var revealed by remember { mutableStateOf(false) }
    val onInteraction = LocalOnUserInteraction.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val border by animateColorAsState(
        if (focused) CofreColors.Accent else CofreColors.Outline,
        label = "border",
    )
    val options =
        if (secret) {
            // The Password keyboard type has no Enter key for newlines, so multi-line secrets use Text.
            KeyboardOptions(keyboardType = if (singleLine) KeyboardType.Password else KeyboardType.Text, autoCorrectEnabled = false)
        } else {
            KeyboardOptions.Default
        }
    val field = @Composable {
        BasicTextField(
            value = value,
            onValueChange = {
                onInteraction()
                onValueChange(it)
            },
            interactionSource = source,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 4,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(CofreColors.Accent),
            keyboardOptions = options,
            visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(CofreColors.Surface)
            .border(1.dp, border, MaterialTheme.shapes.medium)
            .padding(start = 16.dp, end = if (secret) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Column {
                Text(
                    label,
                    modifier = Modifier.clearAndSetSemantics {}, // the field announces the label itself
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HardenedInput(secret, field)
            }
        }
        if (secret) {
            TextButton(onClick = { revealed = !revealed }) {
                Text(if (revealed) "Ocultar" else "Mostrar", color = CofreColors.Accent)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HardenedInput(
    secret: Boolean,
    content: @Composable () -> Unit,
) {
    InterceptPlatformTextInput(
        interceptor =
            object : PlatformTextInputInterceptor {
                override suspend fun interceptStartInputMethod(
                    request: PlatformTextInputMethodRequest,
                    nextHandler: PlatformTextInputSession,
                ): Nothing = nextHandler.startInputMethod(HardenedRequest(request, secret))
            },
        content = content,
    )
}

/** IME flags: no personalized learning on every field; secret fields also ask for no suggestions. */
internal fun hardenedImeOptions(imeOptions: Int): Int = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING

/** Only adds flags to a text input type, so a multi-line field keeps TYPE_TEXT_FLAG_MULTI_LINE (Enter = newline). */
internal fun hardenedInputType(
    inputType: Int,
    secret: Boolean,
): Int =
    if (secret && inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) {
        inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    } else {
        inputType
    }

private class HardenedRequest(
    private val inner: PlatformTextInputMethodRequest,
    private val secret: Boolean,
) : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
        inner.createInputConnection(outAttributes).also {
            outAttributes.imeOptions = hardenedImeOptions(outAttributes.imeOptions)
            outAttributes.inputType = hardenedInputType(outAttributes.inputType, secret)
        }
}

@Preview(backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun CofreTextFieldPreview() =
    CofreTheme {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CofreTextField("usuario", {}, "Usuário", secret = false)
            CofreTextField("segredo", {}, "Senha", secret = true)
        }
    }
