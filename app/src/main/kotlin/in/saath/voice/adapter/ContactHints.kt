package `in`.saath.voice.adapter

import android.content.res.Resources
import `in`.saath.voice.R
import `in`.saath.voice.domain.Contact

internal fun Contact.identifyingDetail() = listOfNotNull(
    relationships.substringBefore(','), nicknamesList.firstOrNull(), spokenName,
    hindiPronunciation, bengaliPronunciation, pronunciations.firstOrNull()
).firstOrNull { it.isNotBlank() && it != exactName }

// Hints belong to the full directory, so filtering or narrowing a voice match
// cannot renumber people. Only the stored ID is used for selection.
internal data class ContactHint(val position: Int, val detail: String?, val fullNumber: Boolean) {
    fun label(resources: Resources) = detail ?: resources.getString(R.string.contact_position, position)
}

internal fun List<Contact>.contactHints(): Map<String, ContactHint> = buildMap {
    for (group in this@contactHints.groupBy { Contact.normalized(it.exactName) }.values) {
        if (group.size < 2) continue
        val endings = group.groupingBy { it.whatsAppNumber?.takeLast(4) }.eachCount()
        val details = group.groupingBy { it.identifyingDetail()?.let(Contact::normalized) }.eachCount()
        group.forEachIndexed { index, contact ->
            val detail = contact.identifyingDetail()?.takeIf { details[Contact.normalized(it)] == 1 }
            val number = contact.whatsAppNumber
            put(contact.id, ContactHint(index + 1, detail, number != null && endings[number.takeLast(4)] != 1))
        }
    }
}
