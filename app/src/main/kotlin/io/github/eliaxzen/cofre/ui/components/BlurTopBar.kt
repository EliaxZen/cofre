package io.github.eliaxzen.cofre.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState

/**
 * Top bar over scrolling content. Backdrop blur needs `dev.chrisbanes.haze:haze-blur` (the declared
 * `haze` artifact only has the effect core), so for now this is a 85% black scrim; [hazeState] is
 * kept so callers already mark their list with `Modifier.hazeSource(hazeState)`.
 * shortcut: no blur, swap the background for `Modifier.hazeBlur(HazeInput.Backdrop(hazeState), style)` once haze-blur is declared.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun BlurTopBar(
    hazeState: HazeState,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.85f))
            .statusBarsPadding(),
    ) { content() }
}
