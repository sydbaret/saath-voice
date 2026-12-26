package in.saath.voice.contact;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import java.util.List;
public class ContactRepositoryTest {
    private ContactRepository repository;
    private Context mockContext;
    private SharedPreferences mockPrefs;
    private Editor mockEditor;
    @Before
    public void setUp() {
        mockContext = mock(Context.class);
        mockPrefs = mock(SharedPreferences.class);
        mockEditor = mock(SharedPreferences.Editor.class);
        when(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs);
        when(mockPrefs.edit()).thenReturn(mockEditor);
        when(mockEditor.putString(anyString(), anyString())).thenReturn(mockEditor);
        when(mockEditor.remove(anyString())).thenReturn(mockEditor);
        when(mockEditor.clear()).thenReturn(mockEditor);
        doNothing().when(mockEditor).apply();
        when(mockPrefs.getString(eq("exact_name"), eq(""))).thenReturn(null);
        when(mockPrefs.getString(eq("spoken_name"), eq(""))).thenReturn(null);
        when(mockPrefs.getString(eq("hindi_pron"), eq(""))).thenReturn(null);
        when(mockPrefs.getString(eq("bengali_pron"), eq(""))).thenReturn(null);
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(null);
        repository = new ContactRepository(mockContext);
    }
    @Test
    public void load_whenEmpty_returnsNull() {
        Contact loaded = repository.load();
        assertNull(loaded);
    }
    @Test
    public void loadAll_whenEmpty_returnsEmptyList() {
        List<Contact> all = repository.loadAll();
        assertEquals(0, all.size());
    }
    @Test
    public void saveAndLoad_contactPersists() {
        Contact c = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        c.ensureId();
        repository.save(c);
        String json = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json);
        Contact loaded = repository.load();
        assertNotNull(loaded);
        assertEquals("Rishu Majumdar", loaded.getExactName());
    }
    @Test
    public void saveMultiple_andLoadAll() {
        Contact c1 = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        c1.ensureId();
        Contact c2 = new Contact("Alice", "Ali", "", "");
        c2.ensureId();
        repository.save(c1);
        String json1 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c1.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json1);
        repository.save(c2);
        String json2 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"},{\"id\":\"%s\",\"exactName\":\"Alice\",\"spokenName\":\"Ali\",\"hindiPronunciation\":\"\",\"bengaliPronunciation\":\"\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c1.getId(), c2.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json2);
        List<Contact> all = repository.loadAll();
        assertEquals(2, all.size());
    }
    @Test
    public void updateContact_byId() {
        Contact c = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        c.ensureId();
        repository.save(c);
        String json1 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json1);
        c.setExactName("Rishu Updated");
        repository.save(c);
        String json2 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Updated\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json2);
        Contact loaded = repository.loadById(c.getId());
        assertNotNull(loaded);
        assertEquals("Rishu Updated", loaded.getExactName());
    }
    @Test
    public void deleteContact() {
        Contact c = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        c.ensureId();
        repository.save(c);
        String json1 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json1);
        int deleted = repository.delete(c.getId());
        assertEquals(1, deleted);
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn("[]");
        Contact loaded = repository.loadById(c.getId());
        assertNull(loaded);
    }
    @Test
    public void clear_removesAll() {
        Contact c = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        c.ensureId();
        repository.save(c);
        String json1 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json1);
        repository.clear();
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn("[]");
        Contact loaded = repository.load();
        assertNull(loaded);
        List<Contact> all = repository.loadAll();
        assertEquals(0, all.size());
    }
    @Test
    public void duplicateHandling_replacesExisting() {
        Contact c = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        c.ensureId();
        repository.save(c);
        String json1 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json1);
        repository.save(c);
        String json2 = String.format("[{\"id\":\"%s\",\"exactName\":\"Rishu Majumdar\",\"spokenName\":\"Rishu\",\"hindiPronunciation\":\"রিশু\",\"bengaliPronunciation\":\"রিশু\",\"nicknames\":\"\",\"relationships\":\"\",\"languageVariations\":\"\"}]", c.getId());
        when(mockPrefs.getString(eq("contacts_json"), any())).thenReturn(json2);
        List<Contact> all = repository.loadAll();
        assertEquals(1, all.size());
    }
}
