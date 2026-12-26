package in.saath.voice.command;
import voice.saath.domain.command.CommandType;
import voice.saath.domain.command.CommandParser;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.command.ResolutionResult;
import in.saath.voice.speech.SpeechResultListener;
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
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CommandParserTest {
    private CommandParser parser;
    private ContactRepository contactRepo;
    @Before
    public void setUp() throws NoSuchFieldException, IllegalAccessException {
        Field instanceField = SpeechConfiguration.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        instanceField.set(null, null);
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = context.getSharedPreferences("speech_config", Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
        SpeechConfiguration.getInstance(context);
        contactRepo = mock(ContactRepository.class);
        parser = new CommandParser(contactRepo, null);
    }
    @Test
    public void parse_findRishu_returnsFindAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("find Rishu");
        assertEquals(CommandType.FIND, cmd.getActionValue());
        assertNotNull(cmd.getContactNameValue());
        assertFalse(cmd.isNegatedValue());
    }
    @Test
    public void parse_openChatRishu_returnsOpenChatAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("Open Rishu chat");
        assertEquals(CommandType.OPEN_CHAT, cmd.getActionValue());
        assertNotNull(cmd.getContactNameValue());
    }
    @Test
    public void parse_callRishu_returnsCallAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("Call Rishu");
        assertEquals(CommandType.CALL, cmd.getActionValue());
        assertNotNull(cmd.getContactNameValue());
    }
    @Test
    public void parse_cancel_returnsCancelAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("cancel");
        assertEquals(CommandType.CANCEL, cmd.getActionValue());
        assertTrue(cmd.isNegatedValue());
    }
    @Test
    public void parse_mixedLanguage_returnsCorrectAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("আমার ছেলের চ্যাট খুলে দাও");
        assertEquals(CommandType.OPEN_CHAT, cmd.getActionValue());
        assertNotNull(cmd.getRelationshipValue());
    }
    @Test
    public void parse_negatedCommand_returnsNegated() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("नहीं खोलना Rishu");
        assertTrue(cmd.isNegatedValue());
    }
    @Test
    public void handleVoiceInput_empty_returnsError() {
        SpeechResultListener listener = new SpeechResultListener() {
            @Override public void onResult(String result) {
                fail("Should error");
            }
            @Override public void onError(String error) {
                assertTrue(error.contains("Unknown command"));
            }
        };
        parser.handleVoiceInput("", listener);
    }
    @Test
    public void handleVoiceInput_unknownAction_returnsError() {
        SpeechResultListener listener = new SpeechResultListener() {
            @Override public void onResult(String result) {
                fail("Should error");
            }
            @Override public void onError(String error) {
                assertTrue(error.contains("Unknown command"));
            }
        };
        parser.handleVoiceInput("unknown thing", listener);
    }
    @Test
    public void resolve_uniqueMatch_returnsSingleContact() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("Rishu", "Rishu", "রিশু", "রিশু");
        c.setRelationships("son");
        c.setId("1");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.FIND, "Rishu", null, false, null, "find Rishu", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
        assertEquals("Rishu", res.getMatches().get(0).getExactName());
    }
    @Test
    public void resolve_multipleMatches_needsSelection() {
        List<Contact> contacts = new ArrayList<>();
        Contact c1 = new Contact("Rishu", "Rishu", "রিশু", "রিশু");
        c1.setRelationships("son");
        c1.setId("1");
        Contact c2 = new Contact("Rishu2", "Rishu2", "রিশু২", "রিশু২");
        c2.setRelationships("son");
        c2.setId("2");
        contacts.add(c1);
        contacts.add(c2);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.FIND, "Rishu", null, false, null, "find Rishu and Amit", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertTrue(res.needsUserSelection());
    }
    @Test
    public void resolve_noMatch_needsTeach() {
        when(contactRepo.loadAll()).thenReturn(new ArrayList<>());
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.FIND, "Unknown", null, false, null, "find Unknown", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertTrue(res.needsTeach());
    }
    @Test
    public void resolve_sharedRelationship_usesNameWhenAvailable() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("Rishu", "Rishu", "রিশু", "রিশু");
        c.setRelationships("son");
        c.setId("1");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.OPEN_CHAT, "Rishu", "son", false, "whatsapp", "मेरे बेटे की चैट खोलो", "hi");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
        assertEquals("Rishu", res.getMatches().get(0).getExactName());
    }
    @Test
    public void resolve_partialName_matchesSubstring() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("Rishumajumdar", "Rishumajumdar", "রিশুমজুমদার", "রিশুমজুমদার");
        c.setRelationships("father");
        c.setId("1");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.FIND, "Rishu", null, false, null, "find Rishu", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
    }
    @Test
    public void resolve_multiplePeople_needsSelection() {
        List<Contact> contacts = new ArrayList<>();
        Contact c1 = new Contact("Rishu", "Rishu", "রিশু", "রিশু");
        c1.setRelationships("son");
        c1.setId("1");
        Contact c2 = new Contact("Rishu2", "Rishu2", "রিশু২", "রিশু২");
        c2.setRelationships("friend");
        c2.setId("2");
        contacts.add(c1);
        contacts.add(c2);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.FIND, "Rishu", null, false, null, "find Rishu and Amit", "en");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertTrue(res.needsUserSelection());
    }
    @Test
    public void handleVoiceInput_cancel_returnsCancelled() {
        SpeechResultListener listener = new SpeechResultListener() {
            @Override public void onResult(String result) {
                assertEquals("Cancelled.", result);
            }
            @Override public void onError(String error) {
                fail("Should not error");
            }
        };
        parser.handleVoiceInput("cancel", listener);
    }
    @Test
    public void debug_print() {
        System.err.println("DEBUG: मेरे बेटे की चैट खोलो -> " + parser.parse("मेरे बेटे की चैट खोलो").toString());
        System.err.flush();
        System.err.println("DEBUG: रिशु को WhatsApp पर ढूँढो -> " + parser.parse("रिशु को WhatsApp पर ढूँढो").toString());
        System.err.flush();
        System.err.println("DEBUG: আমার ছেলের চ্যাট খুলে দাও -> " + parser.parse("আমার ছেলের চ্যাট খুলে দাও").toString());
        System.err.flush();
        System.err.println("DEBUG: রিশুকে WhatsApp-এ খুঁজে দাও -> " + parser.parse("রিশুকে WhatsApp-এ খুঁজে দাও").toString());
        System.err.flush();
        System.err.println("DEBUG: Rishu ka WhatsApp kholo -> " + parser.parse("Rishu ka WhatsApp kholo").toString());
        System.err.flush();
        System.err.println("DEBUG: Find my son on WhatsApp -> " + parser.parse("Find my son on WhatsApp").toString());
        System.err.flush();
    }
    @Test
    public void parse_hindiOpenChat_extractsRelationship() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("मेरे बेटे की चैट खोलो");
        assertEquals(CommandType.OPEN_CHAT, cmd.getActionValue());
        assertNull(cmd.getContactNameValue());
        assertEquals("बेटे", cmd.getRelationshipValue());
        assertEquals("hi", cmd.getLanguageHintValue());
    }
    @Test
    public void parse_hinglishFindRishu_extractsNameAndPlatform() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("रिशु को WhatsApp पर ढूँढो");
        assertEquals(CommandType.FIND, cmd.getActionValue());
        assertEquals("रिशु", cmd.getContactNameValue());
        assertNull(cmd.getRelationshipValue());
        assertEquals("whatsapp", cmd.getPlatformValue());
        assertEquals("hi", cmd.getLanguageHintValue());
    }
    @Test
    public void parse_bengaliOpenChat_extractsRelationship() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("আমার ছেলের চ্যাট খুলে দাও");
        assertEquals(CommandType.OPEN_CHAT, cmd.getActionValue());
        assertNull(cmd.getContactNameValue());
        assertEquals("ছেলের", cmd.getRelationshipValue());
        assertEquals("bn", cmd.getLanguageHintValue());
    }
    @Test
    public void parse_bengaliFindRishu_extractsNameAndPlatform() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("রিশুকে WhatsApp-এ খুঁজে দাও");
        assertEquals(CommandType.FIND, cmd.getActionValue());
        assertEquals("রিশুকে", cmd.getContactNameValue());
        assertNull(cmd.getRelationshipValue());
        assertEquals("whatsapp", cmd.getPlatformValue());
        assertEquals("bn", cmd.getLanguageHintValue());
    }
    @Test
    public void parse_hinglishOpenChat_extractsNameAndPlatform() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("Rishu ka WhatsApp kholo");
        assertEquals(CommandType.OPEN_CHAT, cmd.getActionValue());
        assertEquals("Rishu", cmd.getContactNameValue());
        assertNull(cmd.getRelationshipValue());
        assertEquals("whatsapp", cmd.getPlatformValue());
        assertEquals("en", cmd.getLanguageHintValue());
    }
    @Test
    public void parse_englishFindSon_extractsRelationshipAndPlatform() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("Find my son on WhatsApp");
        assertEquals(CommandType.FIND, cmd.getActionValue());
        assertNull(cmd.getContactNameValue());
        assertEquals("son", cmd.getRelationshipValue());
        assertEquals("whatsapp", cmd.getPlatformValue());
        assertEquals("en", cmd.getLanguageHintValue());
    }
    @Test
    public void resolve_bengaliNameWithSuffix_matchesExact() {
        List<Contact> contacts = new ArrayList<>();
        Contact c = new Contact("রিশু", "রিশু", "রিশু", "রিশু");
        c.setRelationships("son");
        c.setId("1");
        contacts.add(c);
        when(contactRepo.loadAll()).thenReturn(contacts);
        InterpretedCommand cmd = new in.saath.voice.command.InterpretedCommand(in.saath.voice.command.CommandType.FIND, "রিশুকে", null, false, null, "রিশুকে খুঁজে দাও", "bn");
        ResolutionResult res = new ContactResolver().resolve(cmd, contactRepo);
        assertEquals(1, res.getMatches().size());
        assertEquals("রিশু", res.getMatches().get(0).getExactName());
    }
    @Test
    public void parse_voiceCallKeyword_returnsVoiceCallAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("কল রিশু");
        assertEquals(CommandType.VOICE_CALL, cmd.getActionValue());
        assertNotNull(cmd.getContactNameValue());
    }
    @Test
    public void parse_videoCallKeyword_returnsVideoCallAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("ভিডিও কল রিশু");
        assertEquals(CommandType.VIDEO_CALL, cmd.getActionValue());
        assertNotNull(cmd.getContactNameValue());
    }
    @Test
    public void parse_mixedLanguageCall_returnsCallAction() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("call Rishu");
        assertEquals(CommandType.CALL, cmd.getActionValue());
        assertNotNull(cmd.getContactNameValue());
    }
    @Test
    public void parse_unknownAction_returnsUnknown() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("unknown stuff");
        assertEquals(CommandType.UNKNOWN, cmd.getActionValue());
        assertTrue(cmd.getContactNameValue() == null);
    }
    @Test
    public void resolve_unknownAction_needsClarification() {
        in.saath.voice.command.ResolutionResult res = parser.resolve("unknown stuff");
        assertTrue(res.needsClarification());
    }
    @Test
    public void parse_noName_returnsNullContactName() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("কল");
        assertNull(cmd.getContactNameValue());
        assertEquals(CommandType.VOICE_CALL, cmd.getActionValue());
    }
    @Test
    public void parse_cancelDuringClarification_returnsCancel() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("বাতিল");
        assertEquals(CommandType.CANCEL, cmd.getActionValue());
    }
    @Test
    public void parse_negationKeyword_returnsNegated() {
        voice.saath.domain.command.InterpretedCommand cmd = parser.parse("না call রিশু");
        assertTrue(cmd.isNegatedValue());
    }
}
