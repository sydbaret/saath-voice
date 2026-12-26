package `in`.saath.voice.domain.command

import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.single
import org.junit.Assert.*
import org.junit.Test

class CommandParserTest {
    private val repo = object : ContactRepository {
        override val contacts = flowOf(emptyList<Contact>())
        override fun loadAll() = emptyList<Contact>()
        override suspend fun save(contact: Contact) {}
        override suspend fun saveEdit(original: Contact?, replacement: Contact, repairKey: String?, validate: (List<Contact>) -> Unit) {}
        override suspend fun delete(contactId: String, expected: Contact?) = 0
        override suspend fun clear(expected: List<Contact>?) {}
        override suspend fun startRecovery() {}
    }

    private val parser = CommandParser(repo, object : CommandVocabulary {
        override val defaultPlatform = "whatsapp"
        override val stopWords = setOf("the", "my")
        override val findKeywords = setOf("find")
        override val openChatKeywords = setOf("open")
        override val callKeywords = setOf("call")
        override val voiceCallKeywords = setOf("কল")
        override val videoCallKeywords = setOf("video call")
        override val cancelKeywords = setOf("cancel")
        override val relationshipKeywords = setOf("মা", "mother")
        override val negationKeywords = setOf("no")
    })

    @Test fun photoKeywordsMapToChoosePhoto() {
        val cases = listOf(
            "photo",
            "तस्वीर",
            "फोटो",
            "ছবি"
        )
        for (input in cases) {
            val cmd = parser.parse(input)
            assertEquals(CommandType.CHOOSE_PHOTO, cmd.action)
            assertNull(cmd.relationship)
            assertFalse(cmd.isNegated)
            assertFalse(cmd.conflictingRecipients)
        }
    }

    @Test fun choosePhotoDoesNotFallThroughToCall() {
        val cmd = parser.parse("call photo")
        assertEquals(CommandType.CHOOSE_PHOTO, cmd.action)
        assertNull(cmd.relationship)
    }

    @Test fun choosePhotoWithBengaliAndHindi() {
        val cmd = parser.parse("ছবি খোলো")
        assertEquals(CommandType.CHOOSE_PHOTO, cmd.action)
    }

    @Test fun noPhotoActionWhenMissingKeyword() {
        val cmd = parser.parse("hello")
        assertEquals(CommandType.UNKNOWN, cmd.action)
    }
}
