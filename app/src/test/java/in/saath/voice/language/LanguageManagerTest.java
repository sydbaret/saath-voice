package in.saath.voice.language;
import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
public class LanguageManagerTest {
    private LanguageManager manager;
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
        when(mockPrefs.getString("lang_code", "hi")).thenReturn("bn");
        manager = new LanguageManager(mockContext);
    }
    @Test
    public void defaultLanguage_isHindi() {
        reset(mockPrefs);
        assertEquals(Language.HINDI, manager.getCurrent());
    }
    @Test
    public void setBengali_updatesPreference() {
        manager.setLanguage(Language.BENGALI);
        assertEquals(Language.BENGALI, manager.getCurrent());
    }
}
