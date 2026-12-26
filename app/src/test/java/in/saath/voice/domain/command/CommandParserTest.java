package in.saath.voice.domain.command;
import in.saath.voice.domain.Contact;
import in.saath.voice.domain.ContactRepository;
import in.saath.voice.config.SpeechConfiguration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;
import static org.mockito.Mockito.*;
import android.content.Context;
import android.content.SharedPreferences;
import static org.junit.Assert.*;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CommandParserTest {
    private CommandParser parser;
    private ContactRepository contactRepo;
    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
        contactRepo = mock(ContactRepository.class);
        parser = new CommandParser(contactRepo, new SpeechConfiguration(context));
    }
    @Test
    public void parse_findRishu_returnsFindAction() {
        InterpretedCommand cmd = parser.parse("find Rishu");
        assertEquals(CommandType.FIND, cmd.getAction());
        assertNotNull(cmd.getContactName());
        assertFalse(cmd.isNegated());
    }
    @Test
    public void parse_openChatRishu_returnsOpenChatAction() {
        InterpretedCommand cmd = parser.parse("Open Rishu chat");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertNotNull(cmd.getContactName());
    }
    @Test
    public void parse_callRishu_returnsCallAction() {
        InterpretedCommand cmd = parser.parse("Call Rishu");
        assertEquals(CommandType.CALL, cmd.getAction());
        assertNotNull(cmd.getContactName());
    }
    @Test
    public void parse_cancel_returnsCancelAction() {
        InterpretedCommand cmd = parser.parse("cancel");
        assertEquals(CommandType.CANCEL, cmd.getAction());
        assertTrue(cmd.isNegated());
    }
    @Test
    public void parse_mixedLanguage_returnsCorrectAction() {
        InterpretedCommand cmd = parser.parse("আমার ছেলের চ্যাট খুলে দাও");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertNotNull(cmd.getRelationship());
    }
    @Test
    public void parse_negatedCommand_returnsNegated() {
        InterpretedCommand cmd = parser.parse("नहीं खोलना Rishu");
        assertTrue(cmd.isNegated());
    }
    @Test
    public void emptyReportsUnknownCommandAndCannotExecute() {
        InterpretedCommand command = parser.parse("");
        assertEquals(CommandType.UNKNOWN, command.getAction());
        ResolutionResult result = parser.resolve(command);
        assertEquals(Resolution.UNKNOWN_COMMAND, result.getOutcome());
        assertTrue(result.needsClarification());
        assertTrue(result.getMatches().isEmpty());
    }
    @Test
    public void unknownActionReportsUnknownCommandEvenWhenANameMatches() {
        when(contactRepo.loadAll()).thenReturn(List.of(new Contact("unknown thing")));
        InterpretedCommand command = parser.parse("unknown thing");
        assertEquals(CommandType.UNKNOWN, command.getAction());
        ResolutionResult result = parser.resolve(command);
        assertEquals(Resolution.UNKNOWN_COMMAND, result.getOutcome());
        assertTrue(result.needsClarification());
        assertTrue(result.getMatches().isEmpty());
    }
    @Test
    public void resolve_uniqueMatch_returnsSingleContact() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("Rishu", "Rishu", "রিশু", "রিশু", "1", "son");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new InterpretedCommand(CommandType.FIND, "Rishu", null, false, null, "find Rishu", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
        assertEquals("Rishu", res.getMatches().get(0).getExactName());
    }
    @Test
    public void resolve_multipleMatches_needsSelection() {
        List<Contact> contacts = new ArrayList<>();
        Contact c1 = new Contact("Rishu", "Rishu", "রিশু", "রিশু", "1", "son");
        Contact c2 = new Contact("Rishu2", "Rishu2", "রিশু২", "রিশু২", "2", "son");
        contacts.add(c1);
        contacts.add(c2);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new InterpretedCommand(CommandType.FIND, "Rishu", null, false, null, "find Rishu and Amit", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertTrue(res.needsUserSelection());
    }
    @Test
    public void resolve_noMatch_needsTeach() {
        when(contactRepo.loadAll()).thenReturn(new ArrayList<>());
        InterpretedCommand cmd = new InterpretedCommand(CommandType.FIND, "Unknown", null, false, null, "find Unknown", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertTrue(res.needsTeach());
    }
    @Test
    public void resolve_sharedRelationship_usesNameWhenAvailable() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("Rishu", "Rishu", "রিশু", "রিশু", "1", "son");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new InterpretedCommand(CommandType.OPEN_CHAT, "Rishu", "son", false, "whatsapp", "मेरे बेटे की चैट खोलो", "hi");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
        assertEquals("Rishu", res.getMatches().get(0).getExactName());
    }
    @Test
    public void resolve_partialName_matchesSubstring() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("Rishumajumdar", "Rishumajumdar", "রিশুমজুমদার", "রিশুমজুমদার", "1", "father");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new InterpretedCommand(CommandType.FIND, "Rishu", null, false, null, "find Rishu", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
    }
    @Test
    public void resolve_multiplePeople_needsSelection() {
        List<Contact> contacts = new ArrayList<>();
        Contact c1 = new Contact("Rishu", "Rishu", "রিশু", "রিশু", "1", "son");
        Contact c2 = new Contact("Rishu2", "Rishu2", "রিশু২", "রিশু২", "2", "friend");
        contacts.add(c1);
        contacts.add(c2);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new InterpretedCommand(CommandType.FIND, "Rishu", null, false, null, "find Rishu and Amit", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertTrue(res.needsUserSelection());
    }
    @Test
    public void cancellationHasADistinctOutcomeAndDoesNotOfferAnotherAction() {
        ResolutionResult result = parser.resolve("cancel");
        assertEquals(Resolution.CANCELLED, result.getOutcome());
        assertTrue(result.getMatches().isEmpty());
        assertFalse(result.needsClarification());
        assertFalse(result.needsTeach());
        assertFalse(result.needsUserSelection());
    }
    @Test
    public void parse_multilingualSamplesDoNotDependOnPreviousRequest() {
        assertEquals("बेटे", parser.parse("मेरे बेटे की चैट खोलो").getRelationship());
        assertEquals("रिशु", parser.parse("रिशु को WhatsApp पर ढूँढो").getContactName());
        assertEquals("ছেলের", parser.parse("আমার ছেলের চ্যাট খুলে দাও").getRelationship());
        assertEquals("রিশুকে", parser.parse("রিশুকে WhatsApp-এ খুঁজে দাও").getContactName());
        assertEquals("Rishu", parser.parse("Rishu ka WhatsApp kholo").getContactName());
        assertEquals("son", parser.parse("Find my son on WhatsApp").getRelationship());
    }
    @Test
    public void parse_hindiOpenChat_extractsRelationship() {
        InterpretedCommand cmd = parser.parse("मेरे बेटे की चैट खोलो");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertNull(cmd.getContactName());
        assertEquals("बेटे", cmd.getRelationship());
        assertEquals("hi", cmd.getLanguageHint());
    }
    @Test
    public void parse_hinglishFindRishu_extractsNameAndPlatform() {
        InterpretedCommand cmd = parser.parse("रिशु को WhatsApp पर ढूँढो");
        assertEquals(CommandType.FIND, cmd.getAction());
        assertEquals("रिशु", cmd.getContactName());
        assertNull(cmd.getRelationship());
        assertEquals("whatsapp", cmd.getPlatform());
        assertEquals("hi", cmd.getLanguageHint());
    }
    @Test
    public void parse_bengaliOpenChat_extractsRelationship() {
        InterpretedCommand cmd = parser.parse("আমার ছেলের চ্যাট খুলে দাও");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertNull(cmd.getContactName());
        assertEquals("ছেলের", cmd.getRelationship());
        assertEquals("bn", cmd.getLanguageHint());
    }
    @Test
    public void parse_bengaliFindRishu_extractsNameAndPlatform() {
        InterpretedCommand cmd = parser.parse("রিশুকে WhatsApp-এ খুঁজে দাও");
        assertEquals(CommandType.FIND, cmd.getAction());
        assertEquals("রিশুকে", cmd.getContactName());
        assertNull(cmd.getRelationship());
        assertEquals("whatsapp", cmd.getPlatform());
        assertEquals("bn", cmd.getLanguageHint());
    }
    @Test
    public void parse_hinglishOpenChat_extractsNameAndPlatform() {
        InterpretedCommand cmd = parser.parse("Rishu ka WhatsApp kholo");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertEquals("Rishu", cmd.getContactName());
        assertNull(cmd.getRelationship());
        assertEquals("whatsapp", cmd.getPlatform());
        assertEquals("en", cmd.getLanguageHint());
    }
    @Test
    public void parse_englishFindSon_extractsRelationshipAndPlatform() {
        InterpretedCommand cmd = parser.parse("Find my son on WhatsApp");
        assertEquals(CommandType.FIND, cmd.getAction());
        assertNull(cmd.getContactName());
        assertEquals("son", cmd.getRelationship());
        assertEquals("whatsapp", cmd.getPlatform());
        assertEquals("en", cmd.getLanguageHint());
    }
    @Test
    public void resolve_bengaliNameWithSuffix_matchesExact() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("রিশু", "রিশু", "রিশু", "রিশু", "1", "son");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new InterpretedCommand(CommandType.FIND, "রিশুকে", null, false, null, "রিশুকে খুঁজে দাও", "bn");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
        assertEquals("রিশু", res.getMatches().get(0).getExactName());
    }
    @Test
    public void parse_voiceCallKeyword_returnsVoiceCallAction() {
        InterpretedCommand cmd = parser.parse("কল রিশু");
        assertEquals(CommandType.VOICE_CALL, cmd.getAction());
        assertNotNull(cmd.getContactName());
    }
    @Test
    public void parse_videoCallKeyword_returnsVideoCallAction() {
        InterpretedCommand cmd = parser.parse("ভিডিও কল রিশু");
        assertEquals(CommandType.VIDEO_CALL, cmd.getAction());
        assertNotNull(cmd.getContactName());
    }
    @Test
    public void parse_mixedLanguageCall_returnsCallAction() {
        InterpretedCommand cmd = parser.parse("call Rishu");
        assertEquals(CommandType.CALL, cmd.getAction());
        assertNotNull(cmd.getContactName());
    }
    @Test
    public void parse_unknownAction_returnsUnknown() {
        InterpretedCommand cmd = parser.parse("unknown stuff");
        assertEquals(CommandType.UNKNOWN, cmd.getAction());
        assertTrue(cmd.getContactName() == null);
    }
    @Test
    public void resolve_unknownAction_needsClarification() {
        ResolutionResult res = parser.resolve("unknown stuff");
        assertTrue(res.needsClarification());
    }
    @Test
    public void parse_noName_returnsNullContactName() {
        InterpretedCommand cmd = parser.parse("কল");
        assertNull(cmd.getContactName());
        assertEquals(CommandType.VOICE_CALL, cmd.getAction());
    }
    @Test
    public void parse_cancelDuringClarification_returnsCancel() {
        InterpretedCommand cmd = parser.parse("বাতিল");
        assertEquals(CommandType.CANCEL, cmd.getAction());
    }
    @Test
    public void parse_hesitationWordsAreIgnored() {
        InterpretedCommand cmd = parser.parse("umm ah Rishu call");
        assertEquals(CommandType.CALL, cmd.getAction());
        assertEquals("Rishu", cmd.getContactName());
        assertFalse(cmd.getContactName().contains("umm"));
        assertFalse(cmd.getContactName().contains("ah"));
    }

    @Test
    public void parse_informalRelationshipMamaIsRecognized() {
        InterpretedCommand cmd = parser.parse("mama ko call karo");
        assertEquals(CommandType.CALL, cmd.getAction());
        assertEquals("mama", cmd.getRelationship());
    }

    @Test
    public void parse_incompleteSentenceStillParses() {
        InterpretedCommand cmd = parser.parse("Rishu call");
        assertEquals(CommandType.CALL, cmd.getAction());
        assertEquals("Rishu", cmd.getContactName());
    }

    @Test
    public void parse_mixedLanguageWithFillerStillParses() {
        InterpretedCommand cmd = parser.parse("আমার umm ছেলের চ্যাট খোলো রিশু");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertEquals("ছেলের", cmd.getRelationship());
        assertEquals("রিশু", cmd.getContactName());
        assertFalse(cmd.getContactName().contains("umm"));
    }

    @Test
    public void parse_likeYouKnowAreIgnored() {
        InterpretedCommand cmd = parser.parse("like you know open Rishu chat");
        assertEquals(CommandType.OPEN_CHAT, cmd.getAction());
        assertEquals("Rishu", cmd.getContactName());
    }
}
