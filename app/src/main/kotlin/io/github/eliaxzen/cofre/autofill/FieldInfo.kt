package io.github.eliaxzen.cofre.autofill

/** Visão pura de um nó de preenchimento; `id` é o índice estável que o adaptador mapeia para o AutofillId. */
data class FieldInfo(
    val id: Int,
    val hints: List<String> = emptyList(),
    val inputType: Int = TYPE_TEXT,
    val htmlType: String? = null,
    val htmlName: String? = null,
    val htmlId: String? = null,
    val htmlAutocomplete: String? = null,
    val idEntry: String? = null,
    val hint: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val editable: Boolean = true,
    val visible: Boolean = true,
    val enabled: Boolean = true,
    val assistBlocked: Boolean = false,
    val focused: Boolean = false,
    val origin: String? = null,
    val width: Int = 1,
    val height: Int = 1,
) {
    companion object {
        const val TYPE_TEXT = 0x1
    }
}
