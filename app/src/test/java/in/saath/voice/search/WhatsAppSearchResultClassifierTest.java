package in.saath.voice.search;
import in.saath.voice.domain.search.SearchResultNode;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;
public class WhatsAppSearchResultClassifierTest {
    @Test
    public void classify_uniqueContact_returnsReliableMatch() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity()
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.INDIVIDUAL_CONTACT, result.getOverallType());
        assertTrue(result.hasReliableContactMatch());
        assertEquals("Reliable individual contact match found.", result.getStatusMessage());
        assertEquals(1, result.getResults().size());
        assertEquals("Rishu", result.getResults().get(0).getDisplayName());
    }
    @Test
    public void classify_duplicateContacts_returnsDuplicateType() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity(),
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity()
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.DUPLICATE_CONTACT, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("Multiple individual contacts found. Please select one.", result.getStatusMessage());
    }
    @Test
    public void classify_group_returnsGroupType() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("android.widget.TextView", "Family Group", "", "", "com.whatsapp", true, false)
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.GROUP, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("Group results found.", result.getStatusMessage());
    }
    @Test
    public void classify_community_returnsCommunityType() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("android.widget.TextView", "My Community", "", "", "com.whatsapp", true, false)
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.COMMUNITY, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("Community results found.", result.getStatusMessage());
    }
    @Test
    public void classify_messageSearch_returnsMessageSearchType() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("android.widget.TextView", "Message from Rishu", "", "", "com.whatsapp", true, false)
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.MESSAGE_SEARCH, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("Message search results found.", result.getStatusMessage());
    }
    @Test
    public void classify_emptyResults_returnsEmptyType() {
        List<SearchResultNode> nodes = new ArrayList<>();
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.EMPTY_RESULTS, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("No search results found.", result.getStatusMessage());
    }
    @Test
    public void classify_unsupportedStructure_returnsUnsupportedType() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("unknown.Class", "Random Text", "", "", "unknown.pkg", false, false)
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.UNSUPPORTED, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("Unfamiliar screen structure; results could not be classified.", result.getStatusMessage());
    }
    @Test
    public void classify_mixedResults_returnsUnsupportedType() {
        List<SearchResultNode> nodes = List.of(
            new SyntheticNode("android.widget.TextView", "Rishu", "", "", "com.whatsapp", true, false).verifiedIdentity(),
            new SyntheticNode("android.widget.TextView", "Family Group", "", "", "com.whatsapp", true, false)
        );
        WhatsAppSearchResultClassifier classifier = new WhatsAppSearchResultClassifier();
        SearchResultClassification result = classifier.classify(nodes);
        assertEquals(SearchResultType.UNSUPPORTED, result.getOverallType());
        assertFalse(result.hasReliableContactMatch());
        assertEquals("Mixed or unclear results; manual review needed.", result.getStatusMessage());
    }

    @Test
    public void recognizedLabelsAndUnknownShapesDoNotProveIndividualIdentity() {
        var classifier = new WhatsAppSearchResultClassifier();
        for (var node : List.of(
            new SyntheticNode("android.widget.TextView", "Maya", "", "com.whatsapp:id/contactpicker_row_name",
                "com.whatsapp", true, false),
            new SyntheticNode("unknown.Class", "Maya", "", "", "com.whatsapp", false, false))) {
            var result = classifier.classify(List.of(node));
            assertEquals(SearchResultType.UNSUPPORTED, result.getOverallType());
            assertFalse(result.hasReliableContactMatch());
            assertFalse(result.getResults().get(0).isReliable());
        }
    }
}
