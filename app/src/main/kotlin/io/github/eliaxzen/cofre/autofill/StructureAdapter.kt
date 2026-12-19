package io.github.eliaxzen.cofre.autofill

import android.app.assist.AssistStructure
import android.view.View
import android.view.autofill.AutofillId

/**
 * One instance per request. Keeps AutofillIds and web info by field index, never the AssistStructure or its nodes.
 * [captureValues] (save only, R39) also keeps each field's getAutofillValue() text; the holder must call [wipeValues].
 */
class StructureAdapter(
    private val captureValues: Boolean = false,
) {
    private val autofillIds = ArrayList<AutofillId>()
    private val values = ArrayList<CharArray?>()
    private val web = ArrayList<Pair<String?, String?>>()
    private var visited = 0

    fun fields(structure: AssistStructure): List<FieldInfo> {
        val out = ArrayList<FieldInfo>()
        visited = 0
        for (w in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(w).rootViewNode, null, null, out)
            if (visited > MAX_NODES) break
        }
        if (visited > MAX_NODES) {
            // Hostile or huge tree: offer nothing instead of answering late.
            autofillIds.clear()
            web.clear()
            wipeValues()
            return emptyList()
        }
        return out
    }

    fun idOf(index: Int): AutofillId = autofillIds[index]

    /** Text the user typed in the field (a copy the caller owns), null when empty or not text. */
    fun valueOf(index: Int): CharArray? = values.getOrNull(index)?.takeIf { it.isNotEmpty() }?.copyOf()

    /** Only the username and password fields may keep a value (R39); everything else is zeroed right away. */
    fun keepOnly(ids: Collection<Int>) {
        values.forEachIndexed { i, v ->
            if (i !in ids) {
                v?.fill('\u0000')
                values[i] = null
            }
        }
    }

    fun wipeValues() {
        values.forEach { it?.fill('\u0000') }
        values.clear()
    }

    /** Only the component package is system-attested (R1). */
    fun componentPackage(structure: AssistStructure): String? = structure.activityComponent?.packageName

    /** (webDomain, webScheme) of the field, taken from the field itself or its nearest ancestor with a webDomain; never the root. */
    fun webInfoOf(index: Int): Pair<String?, String?> = web[index]

    private fun walk(
        node: AssistStructure.ViewNode,
        parentDomain: String?,
        parentScheme: String?,
        out: MutableList<FieldInfo>,
    ) {
        if (++visited > MAX_NODES) return
        val own = node.webDomain?.takeIf { it.isNotEmpty() }
        val domain = own ?: parentDomain
        val scheme = if (own != null) node.webScheme else parentScheme
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) out += fieldOf(node, id, domain, scheme)
        for (i in 0 until node.childCount) walk(node.getChildAt(i), domain, scheme, out)
    }

    private fun fieldOf(
        node: AssistStructure.ViewNode,
        id: AutofillId,
        domain: String?,
        scheme: String?,
    ): FieldInfo {
        val html = node.htmlInfo
        val attrs = html?.attributes.orEmpty().associate { it.first.lowercase() to it.second }
        val tag = html?.tag?.lowercase()
        autofillIds += id
        web += domain to scheme
        values += if (captureValues) textOf(node) else null
        return FieldInfo(
            id = autofillIds.size - 1,
            hints = node.autofillHints?.toList().orEmpty(),
            inputType = node.inputType,
            htmlType = attrs["type"],
            htmlName = attrs["name"],
            htmlId = attrs["id"],
            htmlAutocomplete = attrs["autocomplete"],
            idEntry = node.idEntry,
            hint = node.hint,
            contentDescription = node.contentDescription?.toString(),
            className = node.className,
            editable = (node.inputType and 0xf) != 0 || tag == "input" || tag == "textarea" || node.className?.endsWith("EditText") == true,
            visible = node.visibility == View.VISIBLE,
            enabled = node.isEnabled,
            assistBlocked = node.isAssistBlocked,
            focused = node.isFocused,
            origin = domain,
            width = node.width,
            height = node.height,
        )
    }

    private fun textOf(node: AssistStructure.ViewNode): CharArray? =
        node.autofillValue
            ?.takeIf { it.isText }
            ?.textValue
            ?.let { cs -> CharArray(cs.length) { cs[it] } }

    private companion object {
        const val MAX_NODES = 2000
    }
}
