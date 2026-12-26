package voice.saath.accessibility

import `in`.saath.voice.R
import `in`.saath.voice.contact.Contact
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics
import `in`.saath.voice.search.SearchResultClassification
import `in`.saath.voice.search.SearchResultNode
import `in`.saath.voice.search.WhatsAppSearchResult
import `in`.saath.voice.search.WhatsAppSearchResultClassifier
import `in`.saath.voice.search.SearchResultType
import android.os.Handler
import android.content.Context
import voice.saath.accessibility.WhatsAppNavigator

public class WhatsAppNavigationFSM(
    private val navigator: WhatsAppNavigator,
    private val targetContact: Contact?,
    private val handler: Handler,
    private val context: Context
) {
    public enum class NavigationState {
        IDLE, OPENING_WHATSAPP, WAITING_WHATSAPP, SEARCHING, ENTERING_NAME,
        WAITING_RESULTS, IDENTIFYING, OPENING_CHAT, VERIFYING,
        COMPLETED, CANCELLED, MANUAL_SELECTION
    }

    private var state = NavigationState.IDLE
    private val navigatorRef = navigator
    private val targetContactRef = targetContact
    private val handlerRef = handler
    private var cancelled = false
    private var feedback = ""
    private val contextRef = context
    private var timeoutMs = SpeechConfiguration.getInstance(context).getWhatsAppTimeoutMs().toLong()

    public fun start() {
        if (state != NavigationState.IDLE) return
        state = NavigationState.OPENING_WHATSAPP
        try {
            feedback = context.getString(R.string.str_whatsapp_opening)
        } catch (e: Exception) {
            feedback = "WhatsApp खोल रहे हैं..."
        }
        navigatorRef.openApp(SpeechConfiguration.getInstance(contextRef).getWhatsAppPackageName())
        if (handlerRef != null) {
            handlerRef.postDelayed(::onTimeout, timeoutMs)
        }
    }

    public fun cancel() {
        cancelled = true
        state = NavigationState.CANCELLED
        if (handlerRef != null) {
            handlerRef.removeCallbacks(::onTimeout)
        }
        feedback = "रद्द किया गया।"
    }

    public fun onWhatsAppLoaded() {
        if (cancelled) return
        state = NavigationState.SEARCHING
        feedback = "खोज शुरू कर रहे हैं..."
        navigatorRef.findSearchControl()
    }

    public fun onSearchControlFound() {
        if (cancelled) return
        state = NavigationState.ENTERING_NAME
        feedback = "संपर्क नाम दर्ज कर रहे हैं..."
        navigatorRef.enterSearchText(targetContactRef!!.getExactName())
    }

    public fun onSearchResultsReceived(nodes: List<SearchResultNode>) {
        if (cancelled) return
        state = NavigationState.IDENTIFYING
        val classification = navigatorRef.analyzeSearchResults(nodes)
        if (!classification.hasReliableContactMatch()) {
            state = NavigationState.MANUAL_SELECTION
            feedback = "पहचान निश्चित नहीं। कृपया मैन्युअल चयन करें।"
            return
        }
        val match = findMatch(classification, targetContactRef!!.getExactName())
        if (match == null) {
            state = NavigationState.MANUAL_SELECTION
            feedback = "मिलान नहीं मिला। कृपया मैन्युअल चयन करें।"
            return
        }
        state = NavigationState.OPENING_CHAT
        feedback = "बातचीत खोल रहे हैं..."
        navigatorRef.openChatForResult(match)
    }

    public fun onChatOpened() {
        if (cancelled) return
        state = NavigationState.VERIFYING
        feedback = "सत्यापन कर रहे हैं..."
        navigatorRef.verifyConversation()
    }

    public fun onVerificationComplete(success: Boolean) {
        if (cancelled) return
        if (handlerRef != null) {
            handlerRef.removeCallbacks(::onTimeout)
        }
        if (success) {
            state = NavigationState.COMPLETED
            feedback = "सफलतापूर्वक खुल गया।"
        } else {
            state = NavigationState.MANUAL_SELECTION
            feedback = "सत्यापन विफल। कृपया मैन्युअल चयन करें।"
        }
    }

    private fun findMatch(classification: SearchResultClassification, expectedName: String): WhatsAppSearchResult? {
        for (r in classification.results) {
            if (r.type == SearchResultType.INDIVIDUAL_CONTACT &&
                r.displayName != null &&
                r.displayName.equals(expectedName, ignoreCase = true)
            ) {
                return r
            }
        }
        return null
    }

    private fun onTimeout() {
        if (cancelled) return
        state = NavigationState.CANCELLED
        feedback = "समय समाप्त। रद्द किया गया।"
    }

    public fun getState(): NavigationState = state
    public fun getFeedback(): String = feedback
    public fun isCancelled(): Boolean = cancelled
}
