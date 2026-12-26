package `in`.saath.voice.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import `in`.saath.voice.accessibility.WhatsAppNavigationFSM.NavigationState
import `in`.saath.voice.accessibility.WhatsAppNavigationFSM.Companion.PACKAGE_NAME
import `in`.saath.voice.search.AccessibilityNodeAdapter
import `in`.saath.voice.search.WhatsAppSearchResult

/** Only contact-picker rows can be selected. Never type into the conversation's message field. */
class WhatsAppNavigator(private val service: AccessibilityService) : NavigationDriver {
    private var openedPicker = false
    var observedWhatsApp = false
        private set

    override fun openApp(packageName: String): Boolean {
        if (packageName != PACKAGE_NAME) return false
        return try {
            val intent = service.packageManager.getLaunchIntentForPackage(PACKAGE_NAME) ?: return false
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun inspectScreen(request: WhatsAppNavigationFSM) {
        val root = currentRoot()
        if (root == null) {
            if (observedWhatsApp) request.screenChanged()
            return
        }
        observedWhatsApp = true
        when (request.state) {
            NavigationState.OPENING_WHATSAPP -> {
                if (root.isPicker()) {
                    request.onWhatsAppLoaded()
                } else if (!openedPicker) {
                    val button = root.visible("fab").singleOrNull()
                    if (button == null && root.visible("conversation_contact_name").isEmpty()) {
                        // The splash screen may arrive first. Wait for the actual chat list.
                        return
                    }
                    // The same id appears on calls and status tabs. Its specific label is mandatory.
                    if (button == null || button.contentDescription?.toString()?.trim()?.lowercase() !in NEW_CHAT) {
                        return request.screenChanged()
                    }
                    openedPicker = button.click()
                    if (!openedPicker) return request.screenChanged()
                }
            }
            NavigationState.SEARCHING -> if (!root.isPicker()) return request.screenChanged()
            NavigationState.ENTERING_NAME -> {
                if (!root.hasQuery(request.targetName)) return request.screenChanged()
                val names = root.visible("contactpicker_row_name")
                if (names.isNotEmpty()) request.onSearchResultsReceived(names.map(::AccessibilityNodeAdapter))
            }
            NavigationState.OPENING_CHAT -> {
                if (root.visible("conversation_contact_name").isNotEmpty()) request.onChatOpened()
            }
            else -> return
        }
        if (request.state == NavigationState.SEARCHING && root.searchBox() != null) {
            request.onSearchControlFound()
        }
    }

    override fun findSearchControl(): Boolean {
        val root = currentRoot()?.takeIf { it.isPicker() } ?: return false
        return root.searchBox() != null || root.visible("menuitem_search").singleOrNull()?.click() == true
    }

    override fun enterSearchText(text: String): Boolean {
        val root = currentRoot()?.takeIf { it.isPicker() } ?: return false
        val box = root.searchBox() ?: return false
        if (!box.isShowingHintText && !box.text.isNullOrBlank() && box.text.toString() != text) return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    override fun openChatForResult(result: WhatsAppSearchResult): Boolean {
        val root = currentRoot()?.takeIf { it.hasQuery(result.displayName) } ?: return false
        val name = root.visible("contactpicker_row_name").singleOrNull() ?: return false
        if (!name.text.toString().trim().equals(result.displayName, ignoreCase = true)) return false
        // A label is often nested inside the actual clickable row. Never click the list itself.
        var row = name
        repeat(3) {
            if (!row.usable() || row.isScrollable) return false
            if (row.isClickable) return row.click()
            row = row.parent ?: return false
        }
        return false
    }

    override fun verifyConversation(expectedName: String): Boolean =
        currentRoot()?.isIndividualChat(expectedName) == true

    override fun requestCall(expectedName: String, video: Boolean): Boolean {
        val root = currentRoot()?.takeIf { it.isIndividualChat(expectedName) } ?: return false
        val id = if (video) "video_call" else "voice_call"
        val button = root.visible(id).singleOrNull() ?: return false
        return button.click()
    }

    private fun currentRoot() = service.rootInActiveWindow?.takeIf { it.packageName?.toString() == PACKAGE_NAME }

    private fun AccessibilityNodeInfo.isPicker() =
        visible("contactpicker_row_name").isNotEmpty() || visible("contactpicker_list").isNotEmpty()

    private fun AccessibilityNodeInfo.searchBox() =
        visible("search_src_text").singleOrNull()?.takeIf { it.isEditable }

    private fun AccessibilityNodeInfo.hasQuery(expected: String): Boolean =
        searchBox()?.text?.toString()?.trim()?.equals(expected, ignoreCase = true) == true

    private fun AccessibilityNodeInfo.isIndividualChat(expected: String): Boolean {
        val title = visible("conversation_contact_name").singleOrNull() ?: return false
        return title.text?.toString()?.trim()?.equals(expected, ignoreCase = true) == true &&
            visible("entry").singleOrNull()?.isEditable == true &&
            visible("group_call").isEmpty() && visible("group_participants").isEmpty()
    }

    private fun AccessibilityNodeInfo.visible(id: String) =
        findAccessibilityNodeInfosByViewId("$PACKAGE_NAME:id/$id").filter { it.usable() }

    private fun AccessibilityNodeInfo.usable() = isVisibleToUser && isEnabled && packageName?.toString() == PACKAGE_NAME

    private fun AccessibilityNodeInfo.click() = isClickable && performAction(AccessibilityNodeInfo.ACTION_CLICK)

    private companion object {
        val NEW_CHAT = setOf("new chat", "नई चैट", "नयी चैट", "নতুন চ্যাট")
    }
}
