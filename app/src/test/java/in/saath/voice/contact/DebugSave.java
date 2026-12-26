package in.saath.voice.contact;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import org.junit.Test;
import static org.mockito.Mockito.*;
import java.util.List;
public class DebugSave {
    @Test
    public void test() {
        Context mockContext = mock(Context.class);
        SharedPreferences mockPrefs = mock(SharedPreferences.class);
        Editor mockEditor = mock(SharedPreferences.Editor.class);
        when(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs);
        when(mockPrefs.edit()).thenReturn(mockEditor);
        when(mockEditor.putString(anyString(), anyString())).thenReturn(mockEditor);
        when(mockEditor.remove(anyString())).thenReturn(mockEditor);
        when(mockEditor.clear()).thenReturn(mockEditor);
        doNothing().when(mockEditor).apply();
        ContactRepository repo = new ContactRepository(mockContext);
        Contact c1 = new Contact("Rishu Majumdar", "Rishu", "রিশু", "রিশু");
        Contact c2 = new Contact("Alice", "Ali", "", "");
        try {
            repo.save(c1);
            System.out.println("save1 ok");
        } catch (Exception e) {
            e.printStackTrace();
        }
        try {
            repo.save(c2);
            System.out.println("save2 ok");
        } catch (Exception e) {
            e.printStackTrace();
        }
        List<Contact> all = repo.loadAll();
        System.out.println("all size=" + all.size());
        for (Contact co : all) {
            System.out.println("co=" + co.getExactName());
        }
    }
}
