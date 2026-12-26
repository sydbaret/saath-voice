package `in`.saath.voice.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import `in`.saath.voice.accessibility.WhatsAppNavigationFSM.Companion.PACKAGE_NAME
import `in`.saath.voice.domain.interaction.NavigationResult

/**
 * WhatsApp labels and conversation titles do not establish a person's identity. The live adapter
 * can launch the app and recognize a few screens for guidance. It cannot select, edit or dial.
 */
internal class WhatsAppNavigator(
    private val context: Context,
    private val service: AccessibilityService?,
    private val canLaunch: () -> Boolean
) : AppLauncher {
    private var lastScreen: NavigationResult? = null
    private var observedWhatsApp = false
    var locked = false
        private set

    override fun openApp(packageName: String): Boolean {
        if (packageName != PACKAGE_NAME) return false
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE_NAME) ?: return false
            intent.setPackage(PACKAGE_NAME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            locked = !unlocked()
            if (locked || !canLaunch()) return false
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun unlocked(): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return power.isInteractive && !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked
    }

    /** No tree, text, node or event source survives a sample. No inspection outside WhatsApp. */
    fun inspectScreen(request: WhatsAppNavigationFSM) {
        if (!request.isLive()) return
        if (!unlocked()) return request.observe(NavigationResult.LOCKED)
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
        if (visible("conversation_contact_name").isNotEmpty() || visible("entry").isNotEmpty() ||
            visible("contactpicker_row_name").isNotEmpty()) return NavigationResult.CHANGED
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
        val NEW_CHAT = setOf("new chat", "नई चैट", "नयी चैट", "নতুন চ্যাট")
    }
}
