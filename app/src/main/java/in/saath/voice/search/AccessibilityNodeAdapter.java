package in.saath.voice.search;
import in.saath.voice.domain.search.SearchResultNode;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
public class AccessibilityNodeAdapter implements SearchResultNode {
    private final AccessibilityNodeInfo node;
    public AccessibilityNodeAdapter(AccessibilityNodeInfo node) {
        this.node = node;
    }
    @Override
    public CharSequence getClassName() {
        return node.getClassName();
    }
    @Override
    public CharSequence getText() {
        return node.getText();
    }
    @Override
    public CharSequence getContentDescription() {
        return node.getContentDescription();
    }
    @Override
    public String getViewIdResourceName() {
        return node.getViewIdResourceName();
    }
    @Override
    public CharSequence getPackageName() {
        return node.getPackageName();
    }
    @Override
    public boolean isClickable() {
        return node.isClickable();
    }
    @Override
    public boolean isFocused() {
        return node.isFocused();
    }
    @Override
    public int getChildCount() {
        return node.getChildCount();
    }
    @Override
    public SearchResultNode getChild(int index) {
        AccessibilityNodeInfo child = node.getChild(index);
        return child != null ? new AccessibilityNodeAdapter(child) : null;
    }
    @Override
    public List<SearchResultNode> findAccessibilityNodeInfosByText(String text) {
        List<SearchResultNode> result = new ArrayList<>();
        List<AccessibilityNodeInfo> list = node.findAccessibilityNodeInfosByText(text);
        if (list != null) {
            for (AccessibilityNodeInfo n : list) {
                result.add(new AccessibilityNodeAdapter(n));
            }
        }
        return result;
    }
}
