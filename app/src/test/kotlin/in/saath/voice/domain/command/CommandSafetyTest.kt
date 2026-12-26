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
    private val parser get() = CommandParser(repository, SpeechConfiguration(context))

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
}
