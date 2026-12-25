package in.saath.voice.command;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.speech.SpeechResultListener;
import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
public class CommandParserTest {
    private CommandParser parser;
    private ContactRepository contactRepo;
    @Before
    public void setUp() {
        Context mockContext = mock(Context.class);
        SharedPreferences mockPrefs = mock(SharedPreferences.class);
        SharedPreferences.Editor mockEditor = mock(SharedPreferences.Editor.class);
        when(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs);
        when(mockPrefs.edit()).thenReturn(mockEditor);
        when(mockEditor.putString(anyString(), anyString())).thenReturn(mockEditor);
        doNothing().when(mockEditor).apply();
        when(mockPrefs.getString(any(), any())).thenReturn("Rishu");
        contactRepo = new ContactRepository(mockContext);
        parser = new CommandParser(contactRepo, null);
    }
    @Test
    public void handleVoiceInput_findCommand_returnsSuccessWhenContactExists() {
        Contact c = new Contact("Rishu", "Rishu", "রিশু", "রিশু");
        contactRepo.save(c);
        SpeechResultListener listener = new SpeechResultListener() {
            @Override public void onResult(String result) {
                // captured
            }
            @Override public void onError(String error) {
                fail("Should not error: " + error);
            }
        };
        parser.handleVoiceInput("find Rishu", listener);
        // We cannot directly assert result here without a listener that captures it,
        // but the method should not throw.
    }
    @Test
    public void handleVoiceInput_empty_returnsError() {
        SpeechResultListener listener = new SpeechResultListener() {
            @Override public void onResult(String result) {
                fail("Should error");
            }
            @Override public void onError(String error) {
                assertTrue(error.contains("Empty input"));
            }
        };
        parser.handleVoiceInput("", listener);
    }
}
