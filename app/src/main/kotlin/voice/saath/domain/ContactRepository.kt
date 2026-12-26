package voice.saath.domain

interface ContactRepository {
    suspend fun getContacts(): List<Contact>
    suspend fun getContactByName(name: String): Contact?
}

data class Contact(
    val exactName: String,
    val relationship: String,
    val platform: String
)
