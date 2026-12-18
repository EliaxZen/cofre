package io.github.eliaxzen.cofre.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreMotion
import io.github.eliaxzen.cofre.ui.theme.CofreTheme

/** List row. Pass a shared-element modifier through [modifier]. No card: hierarchy comes from type and space. */
@Composable
fun ItemRow(
    title: String,
    subtitle: String,
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, CofreMotion.spring, label = "press")
    Row(
        modifier
            .fillMaxWidth()
            .clickable(source, null, role = Role.Button) {
                Haptics.tick(view)
                onClick()
            }.graphicsLayer {
                // after clickable so the pressed scale does not shrink the hit area
                scaleX = scale
                scaleY = scale
            }.heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (favorite) {
            Text(
                "★",
                color = CofreColors.Favorite,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.sizeIn(minWidth = 24.dp).semantics { contentDescription = "Favorito" },
            )
        }
    }
}

@Preview(backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun ItemRowPreview() =
    CofreTheme {
        Column {
            ItemRow("GitHub", "eliax@example.com", favorite = true, onClick = {})
            ItemRow("Banco", "", favorite = false, onClick = {})
        }
    }
