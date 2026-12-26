package in.saath.voice.conversation;
import androidx.annotation.NonNull;
public class ConfirmationParser {
    private static final String[] HINDI_YES = {"हाँ", "जी", "ठीक है", "हाँ ठीक है", "हाँ", "हाँ जी"};
    private static final String[] HINDI_NO = {"नहीं", "मत", "मत खोलना", "मत करना", "नहीं खोलना", "नहीं"};
    private static final String[] HINDI_CANCEL = {"रुक जाओ", "रुकिए", "रुक", "cancel", "बंद करो"};
    private static final String[] BENGALI_YES = {"হ্যাঁ", "ঠিক", "হ্যাঁ ঠিক", "হ্যাঁ", "হ্যাঁ হ্যাঁ"};
    private static final String[] BENGALI_NO = {"না", "না খুলব না", "না", "করবেন না", "না খুলব"};
    private static final String[] BENGALI_CANCEL = {"থামুন", "থাম", "থাম", "বন্ধ করো", "বন্ধ করুন"};
    private static final String[] ENGLISH_YES = {"yes", "yeah", "yep", "sure", "okay", "ok"};
    private static final String[] ENGLISH_NO = {"no", "nope", "not", "don't", "dont", "cancel"};
    private static final String[] ENGLISH_CANCEL = {"stop", "cancel", "quit", "never mind"};

    public static ConfirmationResult parse(@NonNull String raw, String languageHint) {
        String lower = raw.toLowerCase().trim();
        // cancel overrides everything
        if (containsAny(lower, HINDI_CANCEL, BENGALI_CANCEL, ENGLISH_CANCEL)) {
            return new ConfirmationResult(ConfirmationResult.Outcome.CANCELLED, lower);
        }
        // no overrides
        if (containsAny(lower, HINDI_NO, BENGALI_NO, ENGLISH_NO)) {
            return new ConfirmationResult(ConfirmationResult.Outcome.DENIED, lower);
        }
        // yes
        if (containsAny(lower, HINDI_YES, BENGALI_YES, ENGLISH_YES)) {
            return new ConfirmationResult(ConfirmationResult.Outcome.CONFIRMED, lower);
        }
        // ambiguous / retry
        if (lower.isEmpty() || lower.length() < 2) {
            return new ConfirmationResult(ConfirmationResult.Outcome.AMBIGUOUS, lower);
        }
        return new ConfirmationResult(ConfirmationResult.Outcome.AMBIGUOUS, lower);
    }
    private static boolean containsAny(String text, String[]... arrays) {
        for (String[] arr : arrays) {
            for (String w : arr) {
                if (text.contains(w)) return true;
            }
        }
        return false;
    }
    private static String join(String[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append("|");
            sb.append(arr[i]);
        }
        return sb.toString();
    }
}
