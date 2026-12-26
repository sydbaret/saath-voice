package `in`.saath.voice

import android.app.Application
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import `in`.saath.voice.di.appModule
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import `in`.saath.voice.ui.uiModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

class SaathApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val container = startKoin {
            androidContext(this@SaathApplication)
            modules(appModule, uiModule)
        }
        val languages = container.koin.get<LanguageManager>()
        // Keep the first screen, spoken examples and recognizer in the same language.
        if (!languages.hasSelection()) {
            val bengali = resources.configuration.locales[0].language == "bn"
            languages.setLanguage(if (bengali) Language.BENGALI else Language.HINDI)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = getSystemService(LocaleManager::class.java)
            if (locales.applicationLocales.isEmpty) {
                locales.applicationLocales = LocaleList.forLanguageTags(languages.currentCode)
            }
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languages.currentCode))
        }
    }

    override fun onTerminate() {
        stopKoin()
        super.onTerminate()
    }
}
