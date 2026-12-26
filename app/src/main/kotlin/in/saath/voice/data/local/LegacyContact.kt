package `in`.saath.voice.data.local

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.util.Collections
import java.util.UUID

/** The previous SharedPreferences format permits absent fields and null values. */
internal class LegacyContact {
    private val id: String? = null
    private val exactName: String? = null
    private val spokenName: String? = null
    private val hindiPronunciation: String? = null
    private val bengaliPronunciation: String? = null
    private val nicknames: String? = null
    private val relationships: String? = null
    private val languageVariations: String? = null

    fun toRow(): ContactRow {
        require(!exactName.isNullOrBlank()) { "A saved contact is missing its name" }
        return ContactRow(id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            exactName.trim(), spokenName.orEmpty(), hindiPronunciation.orEmpty(),
            bengaliPronunciation.orEmpty(), nicknames.orEmpty(), relationships.orEmpty(),
            languageVariations.orEmpty())
    }
}

internal object NicknameStorage {
    private val gson = Gson()

    fun encode(names: List<String>): String = gson.toJson(names)

    fun decode(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        // Older contacts stored a comma-separated list instead of a JSON array.
        val names = if (raw.trimStart().startsWith("[")) {
            JsonParser.parseString(raw).asJsonArray.map { it.asString }
        } else raw.split(',')
        return Collections.unmodifiableList(names.map(String::trim).filter(String::isNotBlank))
    }
}
