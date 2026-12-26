package in.saath.voice.search;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

public class WhatsAppSearchResultClassifier {

    public SearchResultClassification classify(List<SearchResultNode> nodes) {
        List<WhatsAppSearchResult> results = new ArrayList<>();
        for (SearchResultNode node : nodes) {
            results.add(classifyNode(node));
        }
        return deriveOverall(results);
    }

    private WhatsAppSearchResult classifyNode(SearchResultNode node) {
        String className = node.getClassName() != null ? node.getClassName().toString() : "";
        String text = node.getText() != null ? node.getText().toString() : "";
        String contentDesc = node.getContentDescription() != null ? node.getContentDescription().toString() : "";
        String resourceId = node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "";
        String packageName = node.getPackageName() != null ? node.getPackageName().toString() : "";
        boolean clickable = node.isClickable();

        boolean isWhatsApp = "com.whatsapp".equals(packageName) || text.toLowerCase().contains("whatsapp");

        boolean isContact = false;
        boolean isGroup = false;
        boolean isCommunity = false;
        boolean isMessage = false;

        if (isWhatsApp && !text.isEmpty()) {
            String lower = text.toLowerCase();
            if (lower.contains("community")) {
                isCommunity = true;
                return new WhatsAppSearchResult(SearchResultType.COMMUNITY, text, packageName, resourceId, contentDesc, clickable, false);
            }
            if (lower.contains("group") || lower.contains("groups")) {
                isGroup = true;
                return new WhatsAppSearchResult(SearchResultType.GROUP, text, packageName, resourceId, contentDesc, clickable, false);
            }
            if (lower.contains("message") || lower.contains("messages")) {
                isMessage = true;
                return new WhatsAppSearchResult(SearchResultType.MESSAGE_SEARCH, text, packageName, resourceId, contentDesc, clickable, false);
            }
            // Assume individual contact if no group/community/message keywords
            isContact = true;
            return new WhatsAppSearchResult(SearchResultType.INDIVIDUAL_CONTACT, text, packageName, resourceId, contentDesc, clickable, true);
        }

        // Fallback heuristics based on className / resourceId when packageName is not WhatsApp
        if (className != null && className.contains("TextView") && clickable) {
            isContact = true;
        }
        if (resourceId != null && (resourceId.toLowerCase().contains("group") || resourceId.toLowerCase().contains("community"))) {
            if (isCommunity) {
                isCommunity = true;
            } else {
                isGroup = true;
            }
        }
        if (isContact) {
            return new WhatsAppSearchResult(SearchResultType.INDIVIDUAL_CONTACT, text, packageName, resourceId, contentDesc, clickable, true);
        } else if (isGroup) {
            return new WhatsAppSearchResult(SearchResultType.GROUP, text, packageName, resourceId, contentDesc, clickable, false);
        } else if (isCommunity) {
            return new WhatsAppSearchResult(SearchResultType.COMMUNITY, text, packageName, resourceId, contentDesc, clickable, false);
        } else if (isMessage) {
            return new WhatsAppSearchResult(SearchResultType.MESSAGE_SEARCH, text, packageName, resourceId, contentDesc, clickable, false);
        }

        return new WhatsAppSearchResult(SearchResultType.UNSUPPORTED, text, packageName, resourceId, contentDesc, clickable, false);
    }

    private SearchResultClassification deriveOverall(List<WhatsAppSearchResult> results) {
        if (results.isEmpty()) {
            return new SearchResultClassification(results, SearchResultType.EMPTY_RESULTS, false, "No search results found.");
        }

        int contactCount = 0;
        int groupCount = 0;
        int communityCount = 0;
        int messageCount = 0;
        int unsupportedCount = 0;
        for (WhatsAppSearchResult r : results) {
            switch (r.getType()) {
                case INDIVIDUAL_CONTACT: contactCount++; break;
                case GROUP: groupCount++; break;
                case COMMUNITY: communityCount++; break;
                case MESSAGE_SEARCH: messageCount++; break;
                case UNSUPPORTED: unsupportedCount++; break;
            }
        }

        boolean allContacts = results.stream().allMatch(r -> r.getType() == SearchResultType.INDIVIDUAL_CONTACT);
        boolean allGroups = results.stream().allMatch(r -> r.getType() == SearchResultType.GROUP);
        boolean allCommunities = results.stream().allMatch(r -> r.getType() == SearchResultType.COMMUNITY);
        boolean allMessages = results.stream().allMatch(r -> r.getType() == SearchResultType.MESSAGE_SEARCH);
        boolean allUnsupported = results.stream().allMatch(r -> r.getType() == SearchResultType.UNSUPPORTED);

        boolean reliableContactMatch = false;
        SearchResultType overall;
        String status;

        if (allContacts) {
            if (contactCount > 1) {
                overall = SearchResultType.DUPLICATE_CONTACT;
                status = "Multiple individual contacts found. Please select one.";
                reliableContactMatch = false;
            } else {
                overall = SearchResultType.INDIVIDUAL_CONTACT;
                status = "Reliable individual contact match found.";
                reliableContactMatch = true;
            }
        } else if (allGroups) {
            overall = SearchResultType.GROUP;
            status = "Group results found.";
            reliableContactMatch = false;
        } else if (allCommunities) {
            overall = SearchResultType.COMMUNITY;
            status = "Community results found.";
            reliableContactMatch = false;
        } else if (allMessages) {
            overall = SearchResultType.MESSAGE_SEARCH;
            status = "Message search results found.";
            reliableContactMatch = false;
        } else if (allUnsupported) {
            overall = SearchResultType.UNSUPPORTED;
            status = "Unfamiliar screen structure; results could not be classified.";
            reliableContactMatch = false;
        } else {
            overall = SearchResultType.UNSUPPORTED;
            status = "Mixed or unclear results; manual review needed.";
            reliableContactMatch = false;
        }

        return new SearchResultClassification(results, overall, reliableContactMatch, status);
    }
}
