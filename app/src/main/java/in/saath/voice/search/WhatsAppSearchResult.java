package in.saath.voice.search;

public class WhatsAppSearchResult {
    private final SearchResultType type;
    private final String displayName;
    private final String packageName;
    private final String resourceId;
    private final String contentDescription;
    private final boolean isClickable;
    private final boolean isReliable;

    public WhatsAppSearchResult(SearchResultType type, String displayName, String packageName,
                                 String resourceId, String contentDescription,
                                 boolean isClickable, boolean isReliable) {
        this.type = type;
        this.displayName = displayName;
        this.packageName = packageName;
        this.resourceId = resourceId;
        this.contentDescription = contentDescription;
        this.isClickable = isClickable;
        this.isReliable = isReliable;
    }

    public SearchResultType getType() { return type; }
    public String getDisplayName() { return displayName; }
    public String getPackageName() { return packageName; }
    public String getResourceId() { return resourceId; }
    public String getContentDescription() { return contentDescription; }
    public boolean isClickable() { return isClickable; }
    public boolean isReliable() { return isReliable; }
}
