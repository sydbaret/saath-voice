package `in`.saath.voice.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import org.koin.android.ext.android.inject

class SaathAccessibilityService : AccessibilityService() {
    private val navigation: WhatsAppNavigation by inject()

    override fun onServiceConnected() {
        navigation.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName?.toString() == WhatsAppNavigationFSM.PACKAGE_NAME) {
            navigation.onScreenChanged(this)
        }
    }

    override fun onInterrupt() = navigation.interrupt(this)

    override fun onUnbind(intent: Intent?): Boolean {
        navigation.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        navigation.detach(this)
        super.onDestroy()
    }
}
