package `in`.saath.voice.domain

import java.text.Normalizer
import java.util.UUID

data class Contact @JvmOverloads constructor(
    val exactName: String,
    val spokenName: String = "",
    val hindiPronunciation: String = "",
    val bengaliPronunciation: String = "",
    val id: String = UUID.randomUUID().toString(),
    val relationships: String = "",
    val nicknamesList: List<String> = emptyList(),
    val languageVariations: String = "",
    // Older rows and preference imports contain opaque text in this field.
    val variationsApproved: Boolean = false,
    // Only an explicitly reviewed international number belongs here. Never infer one from an alias.
    val whatsAppNumber: String? = null,
    // Small local JPEG thumbnail, never sent to the speech service or WhatsApp.
    val portrait: String? = null
) {
    val pronunciations = if (variationsApproved) splitTerms(languageVariations) else emptyList()

    // Built on the storage dispatcher for loaded rows. Voice and search use the same terms.
    val searchTerms = (listOf(exactName, spokenName, hindiPronunciation, bengaliPronunciation) + nicknamesList + pronunciations)
        .map(::normalized).filter(String::isNotEmpty).distinct()
    val relationTerms = splitTerms(relationships).map(::normalized).distinct()

    companion object {
        private val spaces = Regex("[\\s\\p{Z}]+")
        private val internationalNumber = Regex("""\+[1-9][0-9]{7,14}""")

        /** Conservative input format only. The user must check who owns the account. */
        @JvmStatic
        fun isValidWhatsAppNumber(value: String?) = value != null && internationalNumber.matches(value)

        // A field containing only shaping controls can look empty in a confirmation.
        internal fun hasDisplayName(value: String) =
            value.any { !it.isWhitespace() && it.category != CharCategory.FORMAT && !it.isISOControl() }

        internal fun splitTerms(text: String) = text.split(',').map(String::trim).filter(String::isNotBlank)

        // Indic shaping controls should not create word boundaries in a spoken name.
        internal fun canonicalText(value: String) = Normalizer.normalize(
            value.replace("\u200C", "").replace("\u200D", "").replace('’', '\''), Normalizer.Form.NFC
        )

        @JvmStatic
        fun normalized(value: String) = canonicalText(value.trim().lowercase().replace(spaces, " "))
    }
}

class DuplicateWhatsAppNumber : IllegalArgumentException()
