package `in`.saath.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.data.local.ContactDatabase
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercise real production bindings, including the oldest supported platform. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34])
class AppIntegrationTest {
    @Test fun importedContactAndEditsAreVisibleToTheInjectedParser() = runTest {
        val app = ApplicationProvider.getApplicationContext<SaathApplication>()
        app.getSharedPreferences("contact_prefs", Context.MODE_PRIVATE).edit()
            .putString("contacts_json", """[{"exactName":"Maya Patel","nicknames":"[\"Mimi\"]","hindiPronunciation":"माया","bengaliPronunciation":"মায়া"}]""")
            .commit()
        val graph = GlobalContext.get()
        val people = graph.get<ContactRepository>()
        val parser = graph.get<CommandParser>()
        val manager = graph.get<VoiceInteractionManager>()
        try {
            val person = people.contacts.first().single()
            assertEquals(person, parser.resolve("find Mimi").matches.single())
            assertEquals(person, parser.resolve("माया की चैट खोलो").matches.single())
            graph.get<LanguageManager>().setLanguage(Language.BENGALI)
            assertEquals("bn-IN", graph.get<SpeechConfiguration>().languageCode)
            assertEquals(person, parser.resolve("মায়াকে খুঁজে দাও").matches.single())
            assertEquals(CommandType.VIDEO_CALL, parser.parse("মায়াকে ভিডিও কল করো।").action)
            people.save(person.copy(nicknamesList = listOf("Mini")))
            assertTrue(parser.resolve("find Mimi").matches.isEmpty())
            assertEquals(person.id, parser.resolve("find Mini").matches.single().id)
            people.delete(person.id)
            assertTrue(parser.resolve("find Mini").matches.isEmpty())
        } finally {
            manager.release()
            graph.get<ContactDatabase>().close()
        }
    }
}
