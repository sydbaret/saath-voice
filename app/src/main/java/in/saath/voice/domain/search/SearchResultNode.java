package in.saath.voice.domain.search;
import java.util.List;
public interface SearchResultNode {
    CharSequence getClassName();
    CharSequence getText();
    CharSequence getContentDescription();
    String getViewIdResourceName();
    CharSequence getPackageName();
    boolean isClickable();
    boolean isFocused();
    /** A display name, resource ID, position or clickable parent is not identity evidence. */
    default boolean isVerifiedIndividual() { return false; }
    int getChildCount();
    SearchResultNode getChild(int index);
    List<SearchResultNode> findAccessibilityNodeInfosByText(String text);
}
