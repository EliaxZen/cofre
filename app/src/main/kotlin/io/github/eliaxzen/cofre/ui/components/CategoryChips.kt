package io.github.eliaxzen.cofre.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreTheme

/** Single-select filter. `selected == null` means "all". Tapping the selected chip clears it. */
@Composable
fun CategoryChips(
    categories: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    LazyRow(
        modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories, key = { it }) { name ->
            val isSelected = name == selected
            val bg by animateColorAsState(
                if (isSelected) CofreColors.Accent else CofreColors.SurfaceRaised,
                label = "chip",
            )
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(bg)
                    .semantics { this.selected = isSelected }
                    .clickable(role = Role.Tab) {
                        Haptics.tick(view)
                        onSelect(if (isSelected) null else name)
                    }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) CofreColors.OnAccent else CofreColors.TextPrimary,
                )
            }
        }
    }
}

@Preview(backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun CategoryChipsPreview() =
    CofreTheme {
        CategoryChips(listOf("Login", "Cart�o", "Nota"), selected = "Login", onSelect = {})
    }
