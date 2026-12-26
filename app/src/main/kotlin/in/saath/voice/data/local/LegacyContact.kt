package `in`.saath.voice.data.local

import android.content.SharedPreferences
import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepair
import `in`.saath.voice.domain.UnreadableContacts
import java.util.Collections
import java.util.UUID

private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()

internal object NicknameStorage {

    fun encode(names: List<String>): String = gson.toJson(names)

    fun decode(raw: String, incoming: Boolean = false): List<String> {
        if (raw.isBlank()) return emptyList()
        val names = if (raw.trimStart().startsWith("[")) {
            // The first Room release accepted lenient arrays and primitive values.
            // Keep those rows readable, but send malformed incoming records for review.
            val array = if (incoming) gson.fromJson(raw, JsonArray::class.java)
                else JsonParser.parseString(raw).asJsonArray
            array.map {
                if (incoming) require(it.isJsonPrimitive && it.asJsonPrimitive.isString)
                it.asString
            }
        } else raw.split(',')
        return Collections.unmodifiableList(names.map(String::trim).filter(String::isNotBlank))
    }
}

/** Keep rejected inputs verbatim in their original preferences until a person reviews them. */
internal class LegacyImport(
    prefs: SharedPreferences,
    allowUnreadable: Boolean,
    reservedIds: List<String>,
    private val pendingKeys: Set<String>
) {
    val valid = mutableListOf<ContactRow>()
    val repairs = mutableListOf<ContactRepair>()
    private val ids = reservedIds.toMutableSet()

    init {
        val values = prefs.all
        val fields = mapOf(
            "exact_name" to "exactName", "spoken_name" to "spokenName",
            "hindi_pron" to "hindiPronunciation", "bengali_pron" to "bengaliPronunciation"
        )
        val hasSingle = fields.keys.any(values::containsKey)
        val raw = values["contacts_json"]?.toString()
        if (!raw.isNullOrBlank()) {
            val array = runCatching { gson.fromJson(raw, JsonArray::class.java) }.getOrNull()
            if (array == null) {
                // Keep the existing explicit retry path when the entire input is unreadable.
                if (!allowUnreadable && !hasSingle) throw UnreadableContacts()
                repairs += ContactRepair("repair:document", Contact(""), raw, wholeDocument = true)
            } else {
                array.forEachIndexed { index, row ->
                    readRow("repair:row:$index", row.takeIf { it.isJsonObject }?.asJsonObject, row.toString())
                }
            }
        }
        if (hasSingle) {
            val single = JsonObject()
            fields.forEach { (key, field) ->
                values[key]?.let { single.addProperty(field, it.toString()) }
            }
            readRow("repair:single", single, single.toString())
        }
    }

    private fun readRow(key: String, row: JsonObject?, source: String) {
        var damaged = false
        fun value(field: String): String {
            val item = row?.get(field) ?: return ""
            if (item.isJsonNull) return ""
            if (item.isJsonPrimitive && item.asJsonPrimitive.isString) return item.asString
            damaged = true
            return ""
        }
        val id = value("id").ifBlank { UUID.randomUUID().toString() }
        val names = try {
            NicknameStorage.decode(value("nicknames"), incoming = true)
        } catch (_: RuntimeException) {
            damaged = true
            emptyList()
        }
        val contact = Contact(value("exactName").trim(), value("spokenName"), value("hindiPronunciation"),
            value("bengaliPronunciation"), id, value("relationships"), names, value("languageVariations"))
        if (damaged || !Contact.hasDisplayName(contact.exactName) || !ids.add(id) || key in pendingKeys) {
            repairs += ContactRepair(key, contact.copy(id = UUID.randomUUID().toString()), source)
        } else {
            valid += contact.toRow()
        }
    }
}
