package `in`.saath.voice

import android.app.Application
import android.app.PendingIntent
import android.service.quicksettings.TileService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.view.View
import android.widget.TextView
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import org.koin.core.context.GlobalContext
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.tile.QuickSettingsTileService
import `in`.saath.voice.ui.MainActivity
import `in`.saath.voice.ui.consumeVoiceShortcut
import `in`.saath.voice.widget.SaathWidgetProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowTileService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceEntryTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun restoringAShortcutTaskFromRecentsDoesNotRequestTheMicrophone() {
        val history = Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_START_VOICE, true)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertFalse(consumeVoiceShortcut(history, locked = false))
        assertFalse(history.hasExtra(MainActivity.EXTRA_START_VOICE))
    }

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
        assertKeepsDrafts(forwarded)
    }

    @Test fun widgetClickRequestsVoiceFromPrivateActivity() {
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val id = manager.createWidget(SaathWidgetProvider::class.java, R.layout.widget_microphone)
        val button = manager.getViewFor(id).findViewById<View>(R.id.widget_mic_button)
        assertTrue(button.performClick())
        assertVoiceShortcut(shadowOf(app).nextStartedActivity)
    }

    @Test @Config(sdk = [29, 34], qualifiers = "en-rUS")
    fun widgetFollowsSelectedLanguageEvenWhenLauncherUsesEnglish() {
        val widgets = shadowOf(AppWidgetManager.getInstance(app))
        val languages = GlobalContext.get().get<LanguageManager>()
        languages.setLanguage(Language.HINDI)
        val id = widgets.createWidget(SaathWidgetProvider::class.java, R.layout.widget_microphone)
        fun mic() = widgets.getViewFor(id).findViewById<TextView>(R.id.widget_mic_button)
        assertEquals("बोलें", mic().text.toString())
        languages.setLanguage(Language.BENGALI)
        assertEquals("বলুন", mic().text.toString())
        assertEquals("হোম স্ক্রিন থেকে এক ট্যাপে বলুন", mic().contentDescription)
        assertTrue(mic().performClick())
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
        assertKeepsDrafts(intent)
    }

    private fun assertKeepsDrafts(intent: Intent) {
        assertEquals(0, intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT != 0)
    }

    @Test @Config(sdk = [34], shadows = [PendingTileShadow::class])
    fun android14TileSendsPrivateImmutableRequestOnlyWhileUnlocked() {
        val tile = Robolectric.buildService(QuickSettingsTileService::class.java).create().get()
        val shadow = Shadow.extract<PendingTileShadow>(tile)
        shadow.setLocked(true)
        tile.onClick()
        assertNull(shadow.pending)
        shadow.setLocked(false)
        tile.onClick()
        val pending = checkNotNull(shadow.pending)
        assertTrue(pending.isImmutable)
        pending.send()
        val request = shadowOf(app).nextStartedActivity
        assertVoiceShortcut(request)
        assertTrue(consumeVoiceShortcut(request, locked = false))
        assertFalse(consumeVoiceShortcut(request, locked = false))
        pending.send()
        val duringLock = shadowOf(app).nextStartedActivity
        assertFalse(consumeVoiceShortcut(duringLock, locked = true))
        assertFalse(consumeVoiceShortcut(duringLock, locked = false))
    }

    // Robolectric handles the Intent overload only. Capture the API 34 platform handoff.
    @Implements(TileService::class)
    class PendingTileShadow : ShadowTileService() {
        var pending: PendingIntent? = null

        @Implementation(minSdk = 34)
        protected fun startActivityAndCollapse(intent: PendingIntent) {
            pending = intent
        }
    }
}
