package io.github.eliaxzen.cofre.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.eliaxzen.cofre.ui.theme.CofreTheme

/** Frosted bar: mark the scrolling content with `Modifier.hazeSource(hazeState)` so it blurs under this bar. */
@Composable
fun BlurTopBar(
    hazeState: HazeState,
    content: @Composable () -> Unit,
) {
    val style =
        remember {
            HazeBlurStyle {
                blurRadius(24.dp)
                colorEffects(listOf(HazeColorEffect.tint(Color.Black.copy(alpha = 0.6f))))
            }
        }
    Box(
        Modifier
            .fillMaxWidth()
            .hazeBlur(input = HazeInput.Backdrop(hazeState), style = style)
            .statusBarsPadding(),
    ) { content() }
}

@Preview(backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun BlurTopBarPreview() =
    CofreTheme {
        val hazeState = rememberHazeState()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            LazyColumn(Modifier.fillMaxSize().hazeSource(hazeState)) {
                items((1..30).toList()) { Text("Item $it", Modifier.padding(16.dp)) }
            }
            BlurTopBar(hazeState) { Text("Cofre", Modifier.padding(16.dp)) }
        }
    }
