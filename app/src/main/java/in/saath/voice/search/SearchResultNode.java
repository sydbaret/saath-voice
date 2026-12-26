package in.saath.voice.search;
import java.util.List;
public interface SearchResultNode {
    CharSequence getClassName();
    CharSequence getText();
    CharSequence getContentDescription();
    String getViewIdResourceName();
    CharSequence getPackageName();
    boolean isClickable();
    boolean isFocused();
    int getChildCount();
    SearchResultNode getChild(int index);
    List<SearchResultNode> findAccessibilityNodeInfosByText(String text);
}
