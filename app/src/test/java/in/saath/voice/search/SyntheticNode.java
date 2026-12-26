package in.saath.voice.search;
import in.saath.voice.domain.search.SearchResultNode;
import java.util.List;
public class SyntheticNode implements SearchResultNode {
    private boolean verified;
    public SyntheticNode verifiedIdentity() { verified = true; return this; }
    @Override public boolean isVerifiedIndividual() { return verified; }
    private final String className;
    private final String text;
    private final String contentDescription;
    private final String viewIdResourceName;
    private final String packageName;
    private final boolean clickable;
    private final boolean focused;
    private final SyntheticNode[] children;
    public SyntheticNode(String className, String text, String contentDescription,
                         String viewIdResourceName, String packageName,
                         boolean clickable, boolean focused, SyntheticNode... children) {
        this.className = className;
        this.text = text;
        this.contentDescription = contentDescription;
        this.viewIdResourceName = viewIdResourceName;
        this.packageName = packageName;
        this.clickable = clickable;
        this.focused = focused;
        this.children = children;
    }
    @Override public CharSequence getClassName() { return className; }
    @Override public CharSequence getText() { return text; }
    @Override public CharSequence getContentDescription() { return contentDescription; }
    @Override public String getViewIdResourceName() { return viewIdResourceName; }
    @Override public CharSequence getPackageName() { return packageName; }
    @Override public boolean isClickable() { return clickable; }
    @Override public boolean isFocused() { return focused; }
    @Override public int getChildCount() { return children == null ? 0 : children.length; }
    @Override public SearchResultNode getChild(int index) {
        if (children == null || index < 0 || index >= children.length) return null;
        return children[index];
    }
    @Override public List<SearchResultNode> findAccessibilityNodeInfosByText(String text) {
        return new java.util.ArrayList<>();
    }
}
