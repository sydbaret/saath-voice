package `in`.saath.voice

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.tile.QuickSettingsTileService
import `in`.saath.voice.ui.MainActivity
import `in`.saath.voice.widget.SaathWidgetProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceEntryTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun launcherDiscardsUntrustedMicrophoneRequests() {
        val main = ComponentName(app, MainActivity::class.java)
        assertFalse(app.packageManager.getActivityInfo(main, 0).exported)
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)!!
            .putExtra(MainActivity.EXTRA_START_VOICE, true)
        assertEquals(ComponentName(app, LauncherActivity::class.java), launch.component)
        Robolectric.buildActivity(LauncherActivity::class.java, launch).create()
        val forwarded = shadowOf(app).nextStartedActivity
        assertEquals(main, forwarded.component)
        assertFalse(forwarded.hasExtra(MainActivity.EXTRA_START_VOICE))
    }

    @Test fun widgetClickRequestsVoiceFromPrivateActivity() {
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val id = manager.createWidget(SaathWidgetProvider::class.java, R.layout.widget_microphone)
        val button = manager.getViewFor(id).findViewById<View>(R.id.widget_mic_button)
        assertTrue(button.performClick())
        assertVoiceShortcut(shadowOf(app).nextStartedActivity)
    }

    @Test @Config(sdk = [33])
    fun quickSettingsTileForwardsVoiceBeforeAndroid14() {
        val tile = Robolectric.buildService(QuickSettingsTileService::class.java).create().get()
        tile.onClick()
        assertVoiceShortcut(shadowOf(app).nextStartedActivity)
    }

    private fun assertVoiceShortcut(intent: Intent) {
        assertEquals(ComponentName(app, MainActivity::class.java), intent.component)
        assertTrue(intent.getBooleanExtra(MainActivity.EXTRA_START_VOICE, false))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
    }
}
