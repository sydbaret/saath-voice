package `in`.saath.voice.domain.interaction

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import androidx.annotation.MainThread

/** The production graph shares one owner across activities, including between captures. */
@MainThread
class VoiceOwner {
    private var active: VoiceInteractionManager? = null

    internal fun acquire(manager: VoiceInteractionManager): Boolean {
        if (active != null) return false
        active = manager
        return true
    }

    internal fun release(manager: VoiceInteractionManager) {
        if (active === manager) active = null
    }
}

internal fun Context.canInteract(): Boolean = try {
    val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
    keyguard != null && power?.isInteractive == true && !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked
} catch (_: RuntimeException) {
    false
}
