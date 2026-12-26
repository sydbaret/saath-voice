package `in`.saath.voice.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import `in`.saath.voice.domain.interaction.canInteract
import androidx.core.net.toUri
import `in`.saath.voice.domain.interaction.ConfirmedNavigation
import android.view.accessibility.AccessibilityNodeInfo
import `in`.saath.voice.accessibility.WhatsAppNavigationFSM.Companion.PACKAGE_NAME
import `in`.saath.voice.domain.interaction.NavigationResult

/**
 * WhatsApp labels and conversation titles do not establish a person's identity. The live adapter
 * can request a number-addressed chat and recognize a few screens for guidance. It never
 * types, selects a search result, accepts a dialog or dials.
 */
internal class WhatsAppNavigator(
    private val context: Context,
    private val service: AccessibilityService?,
    private val confirmed: ConfirmedNavigation,
    private val canLaunch: () -> Boolean
) : AppLauncher {
    private var lastScreen: NavigationResult? = null
    private var observedWhatsApp = false
    var locked = false
        private set

    override fun openApp(packageName: String): Boolean {
        if (packageName != PACKAGE_NAME) return false
        return try {
            val number = confirmed.contact.whatsAppNumber
            val intent = if (number == null) {
                context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME) ?: return false
            } else {
                // WhatsApp Click to Chat. An explicit package prevents browser fallback.
                // Only the already reviewed international digits are shared, never a message.
                Intent(Intent.ACTION_VIEW, "https://wa.me/${number.drop(1)}".toUri())
            }
            intent.setPackage(PACKAGE_NAME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.component?.packageName?.let { it != PACKAGE_NAME } == true) return false
            locked = !context.canInteract()
            if (locked || !canLaunch() || !confirmed.consume()) return false
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    /** No tree, text, node or event source survives a sample. No inspection outside WhatsApp. */
    fun inspectScreen(request: WhatsAppNavigationFSM) {
        if (!request.isLive()) return
        if (!context.canInteract()) return request.observe(NavigationResult.LOCKED)
        val root = service?.rootInActiveWindow
        if (root == null && !observedWhatsApp) return
        if (root?.packageName?.toString() != PACKAGE_NAME) return request.screenChanged()
        observedWhatsApp = true
        val screen = root.screen()
        // Ignore loading. A genuine empty marker, chat list or unfamiliar layout must settle first.
        if (screen != null && (screen == NavigationResult.CHANGED || screen == lastScreen)) {
            request.observe(screen)
        }
        lastScreen = screen
    }

    private fun AccessibilityNodeInfo.screen(): NavigationResult? {
        if (visible("progress").isNotEmpty() || visible("progress_bar").isNotEmpty()) return null
        // A number-shaped title can be an arbitrary display name. Report only the observation
        // of a separate exact international number, never verified account ownership.
        if (GROUP_MARKERS.any { findAccessibilityNodeInfosByViewId("$PACKAGE_NAME:id/$it").isNotEmpty() } ||
            visible("contactpicker_row_name").isNotEmpty() ||
            DIALOG_BUTTONS.any { id -> findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser } }) {
            return NavigationResult.CHANGED
        }
        val titles = visible("conversation_contact_name")
        val entries = visible("entry")
        val numbers = visible("conversation_contact_number")
        if (titles.isNotEmpty() || entries.isNotEmpty() || numbers.isNotEmpty()) {
            val number = confirmed.contact.whatsAppNumber ?: return NavigationResult.CHANGED
            val title = titles.singleOrNull()?.text?.toString()?.trim()
            if ((title != confirmed.contact.exactName && title != number) || entries.singleOrNull()?.isEditable != true ||
                numbers.singleOrNull()?.text?.toString() != number ||
                visible("contactpicker_list").isNotEmpty() || visible("search_src_text").isNotEmpty()) {
                return NavigationResult.CHANGED
            }
            return NavigationResult.NUMBER_VISIBLE
        }
        if (visible("contactpicker_list").isNotEmpty() || visible("search_src_text").isNotEmpty()) {
            // A pre-existing picker could be for forwarding, participants or another operation.
            return if (visible("empty").isNotEmpty() || visible("no_results").isNotEmpty()) {
                NavigationResult.NO_MATCH
            } else NavigationResult.CHANGED
        }
        val fab = visible("fab").singleOrNull() ?: return NavigationResult.UNSUPPORTED
        val label = fab.contentDescription?.toString()?.trim()?.lowercase()
        return if (label in NEW_CHAT) NavigationResult.CHAT_LIST else NavigationResult.CHANGED
    }

    private fun AccessibilityNodeInfo.visible(id: String) =
        findAccessibilityNodeInfosByViewId("$PACKAGE_NAME:id/$id").filter {
            it.isVisibleToUser && it.isEnabled && it.packageName?.toString() == PACKAGE_NAME
        }

    private companion object {
        // A modal control can be disabled while the underlying conversation is still visible.
        val DIALOG_BUTTONS = (1..3).flatMap { listOf("android:id/button$it", "$PACKAGE_NAME:id/button$it") }
        val GROUP_MARKERS = setOf("group_participants", "group_subject", "group_info", "community_name")
        val NEW_CHAT = setOf("new chat", "नई चैट", "नयी चैट", "নতুন চ্যাট")
    }
}
