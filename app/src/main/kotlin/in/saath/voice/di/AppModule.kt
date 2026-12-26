package `in`.saath.voice.di

import android.content.Context
import androidx.room.Room
import `in`.saath.voice.accessibility.WhatsAppNavigation
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.data.local.ContactDatabase
import `in`.saath.voice.data.local.RoomContactRepository
import `in`.saath.voice.domain.ContactRepository
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.interaction.ContactNavigation
import `in`.saath.voice.domain.interaction.VoiceOwner
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import `in`.saath.voice.language.LanguageManager
import `in`.saath.voice.speech.SpeechProviderManager
import `in`.saath.voice.speech.SpeechRecognizer
import `in`.saath.voice.speech.SpeechSynthesisProvider
import `in`.saath.voice.widget.SaathWidgetProvider
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val appModule = module {
    single { SpeechConfiguration(androidContext()) }
    single {
        val app = androidContext()
        LanguageManager(app, get()) { SaathWidgetProvider.refresh(app) }
    }
    single { BackendClient(get()) }
    single { BackendConnectionManager(get(), get()) }
    single { Room.databaseBuilder(androidContext(), ContactDatabase::class.java, "contacts.db").build() }
    single<ContactRepository> {
        RoomContactRepository(get(), androidContext().getSharedPreferences("contact_prefs", Context.MODE_PRIVATE))
    }

    single { VoiceOwner() }
    single { WhatsAppNavigation(get(), androidContext()) }
    single<ContactNavigation> { get<WhatsAppNavigation>() }
    factory { CommandParser(get(), get<SpeechConfiguration>()) }
    factory<SpeechRecognizer> { SpeechProviderManager.recognition(androidContext(), get(), get(), get()) }
    factory<SpeechSynthesisProvider> { SpeechProviderManager.synthesis(androidContext(), get(), get(), get()) }
    factory {
        VoiceInteractionManager(androidContext(), get(), get(), get(), get(), get(),
            AudioPlaybackManager(androidContext()), backend = get(), owner = get())
    }
}
