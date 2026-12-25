package in.saath.voice.contact;
import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
public class ContactRepositoryTest {
    private ContactRepository repository;
    private Context mockContext;
    private SharedPreferences mockPrefs;
    @Before
    public void setUp() {
        mockContext = mock(Context.class);
        mockPrefs = mock(SharedPreferences.class);
        SharedPreferences.Editor mockEditor = mock(SharedPreferences.Editor.class);
        when(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs);
        when(mockPrefs.edit()).thenReturn(mockEditor);
        when(mockEditor.putString(anyString(), anyString())).thenReturn(mockEditor);
        doNothing().when(mockEditor).apply();
        when(mockPrefs.getString("exact_name", null)).thenReturn("Rishu Majumdar");
        when(mockPrefs.getString("spoken_name", "")).thenReturn("Rishu");
        when(mockPrefs.getString("hindi_pron", "")).thenReturn("রিশু");
        when(mockPrefs.getString("bengali_pron", "")).thenReturn("রিশু");
        repository = new ContactRepository(mockContext);
    }
    @Test
    public void saveAndLoad_contactPersists() {
        Contact c = new Contact("Rishu Majumdar", "Rishu", "रिशु", "রিশু");
        repository.save(c);
        Contact loaded = repository.load();
        assertNotNull(loaded);
        assertEquals("Rishu Majumdar", loaded.getExactName());
        assertEquals("রিশু", loaded.getHindiPronunciation());
    }
    @Test
    public void load_whenEmpty_returnsNull() {
        reset(mockPrefs);
        Contact loaded = repository.load();
        assertNull(loaded);
    }
}
