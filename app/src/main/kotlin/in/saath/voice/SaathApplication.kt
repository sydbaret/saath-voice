package `in`.saath.voice

import android.app.Application
import android.content.res.Configuration
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.di.appModule
import `in`.saath.voice.language.LanguageManager
import `in`.saath.voice.speech.SpeechAudio
import `in`.saath.voice.ui.uiModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class SaathApplication : Application() {
    private lateinit var languages: LanguageManager

    override fun onCreate() {
        super.onCreate()
        val container = startKoin {
            androidContext(this@SaathApplication)
            modules(appModule, uiModule)
        }
        languages = container.koin.get()
        languages.reconcile()
        val bridge = container.koin.get<BackendConnectionManager>()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = bridge.setForeground(true)
            override fun onStop(owner: LifecycleOwner) = bridge.setForeground(false)
        })
        CoroutineScope(Dispatchers.IO).launch {
            // Earlier versions persisted a computer credential. Pairing now lasts one session.
            getSharedPreferences("saath_backend_prefs", MODE_PRIVATE).edit {
                remove("pairing_credential").remove("backend_connected").remove("backend_available")
            }
            SpeechAudio.cleanup(this@SaathApplication)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::languages.isInitialized) languages.reconcile()
    }

    override fun onTerminate() {
        stopKoin()
        super.onTerminate()
    }
}
