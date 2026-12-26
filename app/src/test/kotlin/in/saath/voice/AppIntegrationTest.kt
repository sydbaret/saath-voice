package `in`.saath.voice

import android.Manifest
import android.content.Context
import android.os.Looper
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.interaction.ContactNavigation
import `in`.saath.voice.domain.interaction.NavigationResult
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechResultListener
import `in`.saath.voice.speech.SpeechSynthesisProvider
import `in`.saath.voice.ui.HomeViewModel
import `in`.saath.voice.ui.VoicePanel
import `in`.saath.voice.ui.Reply
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.*
import org.robolectric.Shadows.shadowOf
import org.xmlpull.v1.XmlPullParser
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

    @Test fun syntheticCaptureReachesExactlyOneConfirmedHandoffThroughTheRealDirectory() = runTest {
        val app = ApplicationProvider.getApplicationContext<SaathApplication>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val graph = GlobalContext.get()
        val repository = graph.get<ContactRepository>()
        val speech = mock(SpeechRecognizer::class.java)
        val actions = mutableListOf<Pair<CommandType, String>>()
        val navigate = ContactNavigation { request, done ->
            actions += request.action to request.contact.exactName
            done(NavigationResult.HANDOFF)
            Runnable {}
        }
        val manager = VoiceInteractionManager(app, speech, graph.get(), navigate,
            mock(SpeechSynthesisProvider::class.java), graph.get(), mock(AudioPlaybackManager::class.java))
        val home = HomeViewModel(graph.get(), repository, graph.get<BackendConnectionManager>(), manager, navigate)
        val main = shadowOf(Looper.getMainLooper())
        try {
            val contact = Contact("Test Person", nicknamesList = listOf("Mini"))
            repository.saveEdit(null, contact, null) { proposed ->
                assertEquals(contact, graph.get<CommandParser>().resolveAlias("Mini", proposed).matches.single())
            }
            home.start(true)
            home.start(true)
            main.idle()
            assertEquals(VoicePanel.Loading, home.state.value.voice)
            val listener = ArgumentCaptor.forClass(SpeechResultListener::class.java)
            verify(speech, times(1)).startListening(listener.capture())
            listener.value.onReadyForSpeech()
            main.idle()
            assertEquals(VoicePanel.Listening, home.state.value.voice)
            listener.value.onResult("find Mini")
            main.idle()
            val confirmation = home.state.value.voice as VoicePanel.Confirm
            assertTrue(confirmation.prompt.contains(contact.exactName))
            assertNotNull(confirmation.tapReason)
            assertTrue(actions.isEmpty())
            home.confirm()
            home.confirm()
            main.idle()
            assertEquals(listOf(CommandType.FIND to contact.exactName), actions)
            assertTrue(home.state.value.voice is VoicePanel.Success)
        } finally {
            manager.release()
            graph.get<ContactDatabase>().close()
        }
    }

    @Test fun touchCorrectionsAreBoundToTheDisplayedQuestionEvenWhenSpeechFails() = runTest {
        val app = ApplicationProvider.getApplicationContext<SaathApplication>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val graph = GlobalContext.get()
        val repository = graph.get<ContactRepository>()
        val speech = mock(SpeechRecognizer::class.java)
        val actions = mutableListOf<Pair<CommandType, String>>()
        val navigate = ContactNavigation { request, done ->
            actions += request.action to request.contact.exactName
            done(NavigationResult.HANDOFF)
            Runnable {}
        }
        val manager = VoiceInteractionManager(app, speech, graph.get(), navigate,
            mock(SpeechSynthesisProvider::class.java), graph.get(), mock(AudioPlaybackManager::class.java))
        val home = HomeViewModel(graph.get(), repository, graph.get<BackendConnectionManager>(), manager, navigate)
        val main = shadowOf(Looper.getMainLooper())
        fun question() = home.state.value.voice as VoicePanel.Question
        fun answer(reply: Reply) = home.answer(question().options.revision, reply)
        try {
            val one = Contact("First", relationships = "friend")
            val two = Contact("Other", relationships = "friend")
            repository.save(one)
            repository.save(two)
            home.start(true)
            main.idle()
            val command = ArgumentCaptor.forClass(SpeechResultListener::class.java)
            verify(speech).startListening(command.capture())
            command.value.onResult("call friend")
            main.idle()
            assertNotNull(question().tapReason)
            assertEquals(listOf(one.id, two.id), question().options.people.map { it.id })
            answer(Reply.Select(one.id))
            assertEquals(listOf(CommandType.VOICE_CALL, CommandType.VIDEO_CALL), question().options.actions)
            answer(Reply.Choose(CommandType.VIDEO_CALL))
            val first = question().options.revision
            answer(Reply.ChangePerson)
            answer(Reply.Select(two.id))
            val second = question().options.revision
            answer(Reply.Choose(CommandType.VOICE_CALL))
            answer(Reply.Repeat)
            home.answer(first, Reply.Confirm)
            home.answer(second, Reply.Confirm)
            assertTrue(actions.isEmpty())
            assertTrue(question().prompt.contains(two.exactName))
            answer(Reply.Confirm)
            main.idle()
            assertEquals(listOf(CommandType.VOICE_CALL to two.exactName), actions)
            verify(speech).startListening(any())
        } finally {
            manager.release()
            graph.get<ContactDatabase>().close()
        }
    }

    @Test fun backupAndTransferExcludeContactAndAuthorizationStores() {
        val app = ApplicationProvider.getApplicationContext<SaathApplication>()
        val expected = setOf("database/.", "sharedpref/speech_config.xml",
            "sharedpref/contact_prefs.xml", "sharedpref/saath_backend_prefs.xml")
        val exclusions = mutableMapOf<String, MutableSet<String>>()
        for (id in listOf(R.xml.backup_rules, R.xml.data_extraction_rules)) {
            app.resources.getXml(id).use { xml ->
                var section = ""
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG) continue
                    when (xml.name) {
                        "full-backup-content", "cloud-backup", "device-transfer" -> section = xml.name
                        "exclude" -> {
                            val domain = xml.getAttributeValue(null, "domain")
                            val path = xml.getAttributeValue(null, "path")
                            exclusions.getOrPut(section) { mutableSetOf() }.add("$domain/$path")
                        }
                    }
                }
            }
        }
        for (section in listOf("full-backup-content", "cloud-backup", "device-transfer")) {
            assertTrue(section, exclusions.getValue(section).containsAll(expected))
        }
    }
}
