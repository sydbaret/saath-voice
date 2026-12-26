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

    @Test fun oldStringSetDefaultsGetNewHesitationsAndFamilyTermsWithoutOverwritingCustomSets() {
        val prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE)
        val oldRoles = "बेटे,बेटा,माँ,माता,पिता,पिताजी,दादा,दादी,नाना,नानी,भाई,बहन,पत्नी,पति,मित्र,दोस्त,son,daughter,mother,father,brother,sister,wife,husband,friend,student,ছেলে,কন্যা,মা,বাবা,পিতা,দাদা,দিদা,নানা,নানী,ভাই,বোন,স্ত্রী,স্বামী,বন্ধু,শিক্ষার্থী,ছেলের"
        val oldStops = "mere,কি,ka,ke,ko,par,mein,se,aur,bhi,amar,er,ke,te,e,ar,na,मेरे,কি,আমার"
        val uncle = Contact("Uncle", relationships = "mama")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(uncle))
        prefs.edit().putStringSet("relationship_keywords", oldRoles.split(',').toSet()).commit()
        assertEquals(listOf(uncle), parser.resolve("মামাকে কল করো").matches)
        prefs.edit().putStringSet("stop_words", oldStops.split(',').toSet()).commit()
        for (filler in listOf("umm", "you know", "sort of", "okay okay", "uhh", "basically")) {
            assertEquals(filler, listOf(uncle), parser.resolve("$filler call my मामाजी").matches)
        }
        prefs.edit().putStringSet("relationship_keywords", setOf("coach"))
            .putStringSet("stop_words", emptySet()).commit()
        assertNull(parser.parse("call मामाजी").relationship)
        assertEquals("coach", parser.parse("call coach").relationship)
        assertEquals("umm Mira", parser.parse("call umm Mira").contactName)
    }

    @Test fun bengaliNameAcceptsSeparatedObjectMarkerWithoutLosingConflicts() {
        val owner = Contact("One", bengaliPronunciation = "রিশু")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(owner))
        for (name in listOf("রিশুকে", "রিশু কে", "রিশু-কে")) {
            assertEquals(name, listOf(owner), parser.resolve("$name ভিডিও কল করো").matches)
        }
        val literal = Contact("Two", spokenName = "রিশু কে")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(owner, literal))
        assertTrue(parser.resolve("রিশু কে কল করো").needsUserSelection())
        assertTrue(parser.resolve("রিশু কে আর মাকে কল করো").needsClarification())
        assertTrue(parser.resolve("রিশু কে কল করো না").matches.isEmpty())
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
        assertTrue(r1.needsUserSelection())
        assertTrue(parser.resolve("কল মা").needsUserSelection())
        assertTrue(parser.resolve("আমার মাকে কল করো").needsUserSelection())
        assertTrue(parser.resolve("call আমার মা").needsUserSelection())
        assertEquals(coach, parser.resolve("call TENNIS   coach").matches.single())
        assertEquals(coach, parser.resolveAlias("tennis coach", snapshot).matches.single())
        assertTrue(parser.resolve("call DoNotMatch").matches.isEmpty())
    }

    @Test fun approvedPronunciationCollisionsStayAmbiguousAcrossFields() {
        val first = Contact("One", languageVariations = "Green, Blue", variationsApproved = true)
        val second = Contact("Two", nicknamesList = listOf("green"))
        val third = Contact("Three", languageVariations = "GREEN", variationsApproved = true)
        val snapshot = listOf(first, second, third)
        Mockito.`when`(repository.loadAll()).thenReturn(snapshot)
        for (result in listOf(parser.resolveAlias("green", snapshot), parser.resolve("video call Green"))) {
            assertEquals(Resolution.MULTIPLE, result.outcome)
            assertEquals(snapshot, result.matches)
        }
        assertEquals(first, parser.resolve("call Blue").matches.single())
        assertTrue(parser.resolve("call Blu").matches.isEmpty())
    }

    @Test fun fatherResolvesFromEveryScriptIncludingInflectionsAndMixedRequests() {
        val requests = listOf("call my father", "मेरे पिताजी को कॉल करो", "আমার বাবাকে কল করো",
            "বাবার চ্যাট খুলে দাও", "আমার বাবা-কে ভিডিও কল করো", "বাবা কে call karo",
            "mere papa ko call karo", "पिता जी को कॉल करो", "call আমার আব্বা",
            "আমার বা\u200Dবাকে call করো", "open my father's chat", "amar babake call karo")
        for (stored in listOf("father", "পিতা", "বাবা", "পিতার", "पिता", "baap", "Dad")) {
            val target = Contact("First", relationships = stored)
            Mockito.`when`(repository.loadAll()).thenReturn(listOf(target, Contact("Other", relationships = "mother")))
            for (request in requests) {
                val result = parser.resolve(request)
                assertEquals("$stored → $request", Resolution.UNIQUE, result.outcome)
                assertEquals(target.id, result.matches.single().id)
            }
        }
    }

    @Test fun relatedSpellingsHaveOneMeaningAcrossTheDirectory() {
        val groups = listOf(
            "son,बेटे,ছেলের", "daughter,बेटी,মেয়ের", "mother,माँ,মায়ের,মায়ের", "father,पिता,বাবা,baap",
            "brother,भाई,ভাইয়ের", "sister,बहन,বোনের", "wife,पत्नी,স্ত্রীর", "husband,पति,স্বামীর",
            "friend,दोस्त,বন্ধুর", "student,विद्यार्थी,শিক্ষার্থীর", "दादा,ঠাকুরদা", "दादी,ঠাকুমা",
            "nana,नाना,নানার", "nani,नानी,নানী,দিদা", "mama,मामा,মামার", "mami,मामी,মামীর",
            "chacha,चाचा,kaka,কাকা,চাচা", "kaki,काकी,কাকি", "jeth,जेठ,জেঠ", "jethani,जेठानी,জেঠানী",
            "devar,देवर,দেওর,devr,দেবর", "nanad,ननद,ননদ", "bhabhi,भाभी,ভাবী", "bhaiya,भैया,ভাইয়া,দাদা",
            "didi,दीदी,দিদি", "bua,buaa,बुआ,বুয়া,পিসি"
        ).map { it.split(',') }
        val directory = groups.mapIndexed { i, terms -> Contact("Person $i", relationships = terms.first()) }
        Mockito.`when`(repository.loadAll()).thenReturn(directory)
        groups.forEachIndexed { i, terms ->
            for (word in terms) {
                val request = "call my $word"
                assertEquals(request, listOf(directory[i]), parser.resolve(request).matches)
                assertEquals(word, listOf(directory[i]), parser.resolveAlias(word, directory).matches)
            }
        }
    }

    @Test fun everyShippedRelationshipIsDistinctAndReachableThroughTheParser() {
        val terms = VoiceVocabulary.DEFAULT_RELATIONSHIPS.split(',').map(Contact::normalized)
        assertEquals(terms.distinct(), terms)
        for (term in terms) {
            val key = VoiceVocabulary.relation(term)
            assertEquals(term, key, VoiceVocabulary.relation(key))
            val target = Contact("Owner", relationships = key)
            val directory = listOf(target)
            val command = parser.parse("call $term")
            assertNotNull(term, command.relationship)
            assertNull(term, command.contactName)
            assertEquals(term, directory, parser.resolveAlias(term, directory).matches)
        }
    }

    @Test fun equivalentRolesAreAmbiguousAndContradictoryRequestsStayBlocked() {
        val one = Contact("One", relationships = "father")
        val two = Contact("Two", relationships = "বাবা")
        val three = Contact("Three", relationships = "mother")
        Mockito.`when`(repository.loadAll()).thenReturn(listOf(one, two, three))
        for (phrase in listOf("call पिता", "বাবাকে কল করো", "বাবার চ্যাট খোলো", "call baap")) {
            assertEquals(phrase, listOf(one, two), parser.resolve(phrase).matches)
        }
        assertEquals(one, parser.resolve("call বাবা One").matches.single())
        assertTrue(parser.resolve("call বাবা Three").matches.isEmpty())
        assertTrue(parser.resolve("বাবাকে আর মাকে কল করো").needsClarification())
        assertTrue(parser.resolve("call বাবা মা").needsClarification())
        assertTrue(parser.resolve("বাবাকে কল করো না").matches.isEmpty())
        assertTrue(parser.resolve("call বাবারাম").matches.isEmpty())
        assertTrue(parser.resolve("call বাবারবন্ধু").matches.isEmpty())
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
