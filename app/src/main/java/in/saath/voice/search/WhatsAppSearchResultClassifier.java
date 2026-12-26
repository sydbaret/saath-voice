package in.saath.voice.search;

import in.saath.voice.domain.search.SearchResultNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class WhatsAppSearchResultClassifier {
    public SearchResultClassification classify(List<? extends SearchResultNode> nodes) {
        List<WhatsAppSearchResult> results = new ArrayList<>();
        for (SearchResultNode node : nodes) {
            String name = text(node.getText());
            String description = text(node.getContentDescription());
            String id = text(node.getViewIdResourceName());
            String pkg = text(node.getPackageName());
            SearchResultType type = classify(pkg, id, name, description, node.isVerifiedIndividual());
            results.add(new WhatsAppSearchResult(type, name, pkg, id, description,
                    node.isClickable(), type == SearchResultType.INDIVIDUAL_CONTACT));
        }
        if (results.isEmpty()) {
            return new SearchResultClassification(results, SearchResultType.EMPTY_RESULTS, false, "No search results found.");
        }
        SearchResultType type = results.get(0).getType();
        for (WhatsAppSearchResult result : results) {
            if (type != result.getType()) {
                return new SearchResultClassification(results, SearchResultType.UNSUPPORTED, false,
                        "Mixed or unclear results; manual review needed.");
            }
        }
        if (type == SearchResultType.INDIVIDUAL_CONTACT && results.size() > 1) {
            type = SearchResultType.DUPLICATE_CONTACT;
        }
        String status = switch (type) {
            case INDIVIDUAL_CONTACT -> "Reliable individual contact match found.";
            case DUPLICATE_CONTACT -> "Multiple individual contacts found. Please select one.";
            case GROUP -> "Group results found.";
            case COMMUNITY -> "Community results found.";
            case MESSAGE_SEARCH -> "Message search results found.";
            default -> "Unfamiliar screen structure; results could not be classified.";
        };
        return new SearchResultClassification(results, type, type == SearchResultType.INDIVIDUAL_CONTACT, status);
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }

    private static SearchResultType classify(String pkg, String id, String name, String description, boolean verified) {
        if (!"com.whatsapp".equals(pkg) || name.isEmpty()) return SearchResultType.UNSUPPORTED;
        String hints = (id + " " + name + " " + description).toLowerCase(Locale.ROOT);
        if (hints.contains("community") || hints.contains("कम्युनिटी") || hints.contains("কমিউনিটি")) {
            return SearchResultType.COMMUNITY;
        }
        if (hints.contains("group") || hints.contains("ग्रुप") || hints.contains("গ্রুপ")) {
            return SearchResultType.GROUP;
        }
        if (hints.contains("message") || hints.contains("संदेश") || hints.contains("মেসেজ")) {
            return SearchResultType.MESSAGE_SEARCH;
        }
        return verified ? SearchResultType.INDIVIDUAL_CONTACT : SearchResultType.UNSUPPORTED;
    }
}
