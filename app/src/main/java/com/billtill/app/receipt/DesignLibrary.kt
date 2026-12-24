package com.billtill.app.receipt

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A design the owner saved under a name, to come back to later. */
@Serializable
data class SavedDesign(
    val name: String,
    val savedAt: Long,
    val template: ReceiptTemplate
)

/**
 * The list of named designs, as plain Kotlin. It is kept in one setting
 * (see TemplateStore), so a backup carries it too.
 */
object DesignLibrary {
    const val MAX_DESIGNS = 12
    const val MAX_NAME = 40

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true; coerceInputValues = true }

    /** A name as it is kept: trimmed, one space between words, not too long. */
    fun cleanName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim()

    /**
     * [list] with [template] saved as [name], newest first. A design that
     * already has that name (in any letter case) is replaced. Null if the
     * name is blank, or the list is already full of other designs.
     */
    fun with(list: List<SavedDesign>, name: String, template: ReceiptTemplate, now: Long): List<SavedDesign>? {
        val clean = cleanName(name)
        if (clean.isEmpty()) return null
        val others = list.filterNot { it.name.equals(clean, ignoreCase = true) }
        if (others.size >= MAX_DESIGNS) return null
        return listOf(SavedDesign(clean, now, template.copy(canvasHeightDp = 0f))) + others
    }

    fun without(list: List<SavedDesign>, name: String): List<SavedDesign> = list.filterNot { it.name == name }

    /** Whether saving under [name] would replace a design already there. */
    fun replaces(list: List<SavedDesign>, name: String): Boolean {
        val clean = cleanName(name)
        return list.any { it.name.equals(clean, ignoreCase = true) }
    }

    fun encode(list: List<SavedDesign>): String = json.encodeToString(list)

    /** The saved designs in [text]; nothing if it is missing or unreadable. Each one is made safe to print. */
    fun decode(text: String?): List<SavedDesign> {
        if (text.isNullOrBlank()) return emptyList()
        val list = runCatching { json.decodeFromString<List<SavedDesign>>(text) }.getOrDefault(emptyList())
        return list.take(MAX_DESIGNS).map { it.copy(name = cleanName(it.name), template = it.template.sanitized()) }
            .filter { it.name.isNotEmpty() }
    }
}
