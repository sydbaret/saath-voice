package `in`.saath.voice.domain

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
    fun hasNickname(name: String) = nicknamesList.any { it.equals(name.trim(), ignoreCase = true) }
}
