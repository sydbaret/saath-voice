package `in`.saath.voice.domain.command

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.ContactRepository
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommandSafetyTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val repository = Mockito.mock(ContactRepository::class.java)
    private val parser by lazy { CommandParser(repository, SpeechConfiguration(context)) }

    @Test fun homeScreenChatInstructionsLeadToOneMatchingContact() {
        val person = Contact("Nora", "Nora", "नोरा", "নোরা")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(person))
        for (phrase in listOf("नोरा की चैट खोलो", "নোরা চ্যাট খোলো", "Nora open chat")) {
            assertEquals(phrase, CommandType.OPEN_CHAT, parser.parse(phrase).action)
            assertEquals(phrase, person.id, parser.resolve(phrase).matches.single().id)
        }
    }

    @Test fun wordBoundariesAndMixedLanguage() {
        assertEquals(CommandType.UNKNOWN, parser.parse(null).action)
        assertEquals(CommandType.UNKNOWN, parser.parse("recall").action)
        assertEquals("Nora Jackson", parser.parse("call Nora Jackson").contactName)
        assertFalse(parser.parse("call Nora Jackson").isNegated)
        assertEquals(CommandType.VIDEO_CALL, parser.parse("रिशु को वीडियो कॉल करो।").action)
        assertEquals("রিশুকে", parser.parse("রিশুকে ভিডিও কল করো।").contactName)
        assertTrue(parser.parse("don't call Nora").isNegated)
        assertEquals(CommandType.CANCEL, parser.parse("cancel call Nora").action)
    }

    @Test fun bengaliSuffixDoesNotMatchUnrelatedNameWithSameFirstLetter() {
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(
            Contact("Rishu", "Rishu", "रिशु", "রিশু"), Contact("Rita", "Rita", "रीता", "রিতা")
        ))
        assertEquals("Rishu", parser.resolve("রিশুকে খুঁজে দাও").matches.single().exactName)
        assertTrue(parser.resolve("রাহুলকে খুঁজে দাও").matches.isEmpty())
        assertTrue(parser.resolve("रुचि को कॉल करो").matches.isEmpty())
        assertTrue(parser.resolve("না call রিশু").matches.isEmpty())
    }

    @Test fun nameAndRelationshipMustAgree() {
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(
            Contact("Mira", "Mira", "", "", relationships = "sister"),
            Contact("Meena", "Meena", "", "", relationships = "daughter")
        ))
        assertTrue(parser.resolve("call my daughter Mira").matches.isEmpty())
        assertEquals("Meena", parser.resolve("मेरी बेटी को कॉल करो").matches.single().exactName)
    }

    @Test fun legacyKeywordPreferencesAndEmptyOverrides() {
        val prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE)
        prefs.edit().putString("stop_words", "please,kindly").putString("call_keywords", "dial, ring,").commit()
        assertEquals("Mira", parser.parse("kindly dial Mira").contactName)
        assertEquals(CommandType.UNKNOWN, parser.parse("call Mira").action)
        prefs.edit().putStringSet("stop_words", setOf("kindly")).putString("call_keywords", "").commit()
        assertEquals(CommandType.UNKNOWN, parser.parse("dial Mira").action)
        assertEquals("Mira", parser.parse("kindly find Mira").contactName)
    }

    @Test fun existingInstallReceivesTheSameMultilingualVocabularyAsFreshInstall() {
        context.getSharedPreferences("speech_config", Context.MODE_PRIVATE).edit()
            .putString("stop_words", "mere,কি,ka,ke,ko,par,mein,se,aur,bhi,amar,er,ke,te,e,ar,na,मेरे,কি,আমার")
            .putString("call_keywords", "call")
            .putString("video_call_keywords", "ভিডিও কল,video call")
            .putString("negation_keywords", "नहीं,না,no,don")
            .commit()
        assertEquals("माया", parser.parse("माया की चैट खोलो").contactName)
        val request = parser.parse("रिशु को वीडियो कॉल करो।")
        assertEquals(CommandType.VIDEO_CALL, request.action)
        assertEquals("रिशु", request.contactName)
        assertTrue(parser.parse("कॉल मत करो").isNegated)
    }

    @Test fun exactCallsAreSeparateFromSearchSuggestions() {
        val joanne = Contact("Joanne")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(joanne))
        for (utterance in listOf("call Ann", "voice call Ann", "video call Ann", "open chat Ann")) {
            val result = parser.resolve(utterance)
            assertTrue(utterance, result.matches.isEmpty())
            assertTrue(utterance, result.needsClarification())
        }
        assertEquals(joanne, parser.resolve("find Ann").matches.single())
        val ann = Contact("Ann")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(ann, joanne))
        assertEquals(ann, parser.resolve("call Ann").matches.single())
        assertTrue(parser.resolve("find Ann").needsUserSelection())
    }

    @Test fun competingRecipientsNeverFallThroughToTheLastRelationship() {
        val son = Contact("Arun", relationships = "son")
        val daughter = Contact("Maya", relationships = "daughter")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(son, daughter))
        for (utterance in listOf("call my son aur daughter", "call son daughter", "call son or daughter",
            "बेटे और बेटी को कॉल करो", "কল ছেলে ও মেয়ে", "call Arun and Maya")) {
            assertTrue(utterance, parser.resolve(utterance).needsClarification())
            assertTrue(utterance, parser.resolve(utterance).matches.isEmpty())
        }
        assertEquals(son, parser.resolve("मेरे बेटे की चैट खोलो").matches.single())
        assertEquals(son, parser.resolve("আমার ছেলের চ্যাট খুলে দাও").matches.single())
    }

    @Test fun useTheSameVocabularyForTeachingAndCalling() {
        val nickname = Contact("Maya", nicknamesList = listOf("মা"), languageVariations = "DoNotMatch")
        val parent = Contact("Mira", relationships = "mother")
        val coach = Contact("Anna", relationships = "tennis coach")
        val snapshot = listOf(nickname, parent, coach)
        Mockito.`when`(repository.loadAll()).thenReturn(snapshot)
        val r1 = parser.resolveAlias("মা", snapshot)
        val s = "মা"
        java.io.File("/tmp/debug3.txt").writeText("DEBUG raw hex: ${s.toByteArray().joinToString(",") { "%02x".format(it) }}\n")
        java.io.File("/tmp/debug3.txt").appendText("DEBUG resolveAlias মা: matches=${r1.matches.map { it.exactName }}, needsUserSelection=${r1.needsUserSelection()}, outcome=${r1.outcome}\n")
        assertTrue(r1.needsUserSelection())
        assertTrue(parser.resolve("কল মা").needsUserSelection())
        assertTrue(parser.resolve("আমার মাকে কল করো").needsUserSelection())
        assertTrue(parser.resolve("call আমার মা").needsUserSelection())
        assertEquals(coach, parser.resolve("call TENNIS   coach").matches.single())
        assertEquals(coach, parser.resolveAlias("tennis coach", snapshot).matches.single())
        assertTrue(parser.resolve("call DoNotMatch").matches.isEmpty())
    }

    @Test fun mixedScriptNamesResolveAndRegionalNegationsWin() {
        val maya = Contact("Maya", bengaliPronunciation = "মায়া")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(maya))
        for (utterance in listOf("মায়া কো WhatsApp पर ঢুঁঢ়ো", "মায়াকে ভিডিও কল করো।",
            "Maya को वीडियो कॉल करो।", "Maya ko video call karo")) {
            assertEquals(utterance, maya, parser.resolve(utterance).matches.single())
        }
        for (utterance in listOf("don’t call Maya", "না কল মায়া", "Maya ko call mat karo",
            "नहीं कॉल Maya", "nahin call Maya", "বন্ধ কল মায়া")) {
            assertTrue(utterance, parser.parse(utterance).isNegated)
            assertTrue(utterance, parser.resolve(utterance).matches.isEmpty())
        }
    }
}
