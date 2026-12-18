package io.github.eliaxzen.cofre.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CofreShapes =
    Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
    )

/** 4 dp grid. */
object CofreSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
}

@Composable
fun CofreTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CofreColorScheme,
        typography = CofreTypography,
        shapes = CofreShapes,
        content = content,
    )
}
