package io.github.eliaxzen.cofre.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.eliaxzen.cofre.autofill.domain.HostNormalizer
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.ItemLinks

sealed interface LinkEdit {
    data class Ok(
        val links: ItemLinks,
    ) : LinkEdit

    data class Invalid(
        val reason: String,
    ) : LinkEdit
}

object LinksEditing {
    /** Host sem registrável é aceito: o casamento o trata como host exato e fraco (R15). */
    fun addDomain(
        links: ItemLinks,
        raw: String,
    ): LinkEdit {
        val host = HostNormalizer.normalize(raw.trim()) ?: return LinkEdit.Invalid("Site inválido. Use só o endereço, como exemplo.com.")
        if (host in links.domains) return LinkEdit.Invalid("Esse site já está vinculado.")
        return LinkEdit.Ok(links.copy(domains = links.domains + host))
    }

    fun removeDomain(
        links: ItemLinks,
        host: String,
    ) = links.copy(domains = links.domains - host)

    fun removeApp(
        links: ItemLinks,
        pkg: String,
        certs: List<String>,
    ) = links.copy(apps = links.apps.filterNot { it.pkg == pkg && it.certs.toSet() == certs.toSet() })

    fun suggestFromUrl(url: String): String? = HostNormalizer.hostOfUrl(url)
}

/** Edita os vínculos de um item. Vínculos de app só nascem nos fluxos de auth e de salvar; aqui só se removem. */
@Composable
fun LinksEditor(
    links: ItemLinks,
    url: String,
    onChange: (ItemLinks) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun add(raw: String) {
        when (val r = LinksEditing.addDomain(links, raw)) {
            is LinkEdit.Ok -> {
                onChange(r.links)
                input = ""
                error = null
            }
            is LinkEdit.Invalid -> error = r.reason
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Preenchimento automático", style = MaterialTheme.typography.titleLarge, color = CofreColors.TextPrimary)
        Text("Apps vinculados", color = CofreColors.TextSecondary)
        if (links.apps.isEmpty()) Text("Nenhum app vinculado.", color = CofreColors.TextSecondary)
        links.apps.forEach { a ->
            LinkRow(a.pkg, "Remover app ${a.pkg}") { onChange(LinksEditing.removeApp(links, a.pkg, a.certs)) }
        }
        Text("Sites vinculados", color = CofreColors.TextSecondary)
        if (links.domains.isEmpty()) Text("Nenhum site vinculado.", color = CofreColors.TextSecondary)
        links.domains.forEach { d -> LinkRow(d, "Remover site $d") { onChange(LinksEditing.removeDomain(links, d)) } }
        CofreTextField(
            input,
            {
                input = it
                error = null
            },
            "Adicionar site",
            secret = false,
        )
        error?.let { Text(it, color = CofreColors.Danger) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { add(input) }, enabled = input.isNotBlank()) { Text("Adicionar site", color = CofreColors.Accent) }
            val suggestion = LinksEditing.suggestFromUrl(url)
            TextButton(onClick = { suggestion?.let(::add) }, enabled = suggestion != null) {
                Text("Sugerir a partir da URL", color = CofreColors.Accent)
            }
        }
        Text("Associação feita por você, não verificada pelo site.", color = CofreColors.TextSecondary)
    }
}

@Composable
private fun LinkRow(
    text: String,
    removeDescription: String,
    onRemove: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = CofreColors.TextPrimary)
        TextButton(
            onClick = onRemove,
            modifier = Modifier.semantics { contentDescription = removeDescription },
        ) { Text("Remover", color = CofreColors.Danger) }
    }
}
