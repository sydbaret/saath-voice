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
    val languageVariations: String = ""
) {
    // Built on the storage dispatcher for loaded rows. Voice and search use the same terms.
    val searchTerms = (listOf(exactName, spokenName, hindiPronunciation, bengaliPronunciation, languageVariations) + nicknamesList)
        .map(::normalized).filter(String::isNotEmpty).distinct()
    val relationTerms = relationships.split(',').map(::normalized).filter(String::isNotEmpty).distinct()

    fun hasNickname(name: String) = nicknamesList.any { normalized(it) == normalized(name) }

    companion object {
        private val spaces = Regex("\\s+")

        @JvmStatic
        fun normalized(value: String) = Normalizer.normalize(
            value.trim().lowercase().replace(spaces, " "), Normalizer.Form.NFC
        )
    }
}
