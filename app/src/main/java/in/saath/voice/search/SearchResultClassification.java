package in.saath.voice.search;

import java.util.List;

public class SearchResultClassification {
    private final List<WhatsAppSearchResult> results;
    private final SearchResultType overallType;
    private final boolean reliableContactMatchExists;
    private final String statusMessage;

    public SearchResultClassification(List<WhatsAppSearchResult> results,
                                        SearchResultType overallType,
                                        boolean reliableContactMatchExists,
                                        String statusMessage) {
        this.results = results;
        this.overallType = overallType;
        this.reliableContactMatchExists = reliableContactMatchExists;
        this.statusMessage = statusMessage;
    }

    public List<WhatsAppSearchResult> getResults() { return results; }
    public SearchResultType getOverallType() { return overallType; }
    public boolean hasReliableContactMatch() { return reliableContactMatchExists; }
    public String getStatusMessage() { return statusMessage; }
}
