# Saath · साथ · সাথী

Saath helps Hindi and Bengali speakers find a saved contact and open WhatsApp. It can interpret requests to find a contact, open a chat, or make a voice or video call. **You choose the recipient and press the call button yourself in WhatsApp.** A matching display name alone cannot establish who owns an account.

## Try Saath

1. On Android 10 or later, choose Hindi or Bengali. Add a contact with the name shown in WhatsApp. You can add a pronunciation, relationship or nickname. Teach Once checks the name against your saved contacts before accepting it.
2. Tap the microphone in the app, on the home-screen widget or in Quick Settings. Allow microphone access when asked. Wait for the listening cue before speaking.
3. Say the name and intended action. Review both before confirming. You can cancel, try again, add a missing contact or choose between matches. If Saath cannot finish reading the confirmation aloud, use the on-screen controls.
4. Once WhatsApp opens, find the intended person and verify the chat. For a call, choose voice or video yourself. Saath cannot verify who answered or whether a call connected.

For example, after saving the corresponding name or relationship, try the following.

| Intent | हिन्दी | বাংলা |
|---|---|---|
| Ask for a video call | माँ को वीडियो कॉल करो | মাকে ভিডিও কল করো |
| Confirm | हाँ | হ্যাঁ |
| Cancel | नहीं | না |

The optional accessibility service checks visible WhatsApp controls and labels during a confirmed handoff. It does not type, select recipients or press buttons. Screen information stays on the phone. You can decline in Saath or turn the service off in Android settings. Contacts stay in local Room storage. Backup rules exclude the contact database, legacy records and pairing preferences. If an old contact could not be imported, review the recovery notice before removing any app data.

## Speech options

Android speech is the default. Installed recognition and synthesis engines determine language support and whether audio leaves the phone. The optional [Sarvam bridge setup and API checks](backend/README.md) explain how to pair with a trusted computer over USB. Sarvam receives submitted recordings (up to 30 seconds) and prompts, which may contain names. The app does not sync contact lists or WhatsApp screens to the bridge.

Keep the Sarvam API key **only on the computer**. Pair with the public Saath-bridge.txt certificate and the one-time code. Both the Android client and bridge must support protocol 2. If the bridge restarts, transfer its new public certificate and pair again. A disconnected session returns to Android speech. No failed speech request is automatically replayed.

## Build and verify

Use JDK 17 or 21, the Android SDK platform and build tools for API 36, and the Gradle wrapper. Set ANDROID_HOME or use an untracked local.properties. From the project root run

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease build
./verify-release.sh
(cd backend && npm ci --ignore-scripts && npm test)
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The optimized release APK at `app/build/outputs/apk/release/app-release-unsigned.apk` needs external signing before installation. The release check enforces a 5 MiB unsigned APK budget. See [release gates and verification evidence](ENGINEERING_REMEDIATION.md) before distributing a build.

On a disposable emulator with an empty app database and microphone permission initially denied, run `./gradlew :app:connectedDebugAndroidTest`. These tests change language, edit synthetic contacts and exercise permissions and pairing controls. The [Android-to-Node contract](backend/README.md#verification) runs separately. Only the explicitly requested live provider test costs Sarvam credits.

## Project guide

The Android app uses the single Gradle module `:app` and namespace `in.saath.voice`.

- `ui` contains Material 3 screens and ViewModels with StateFlow. Saved contact drafts are revalidated against current storage when written.
- `domain` contains command parsing, contact resolution and conversation rules. VoiceTurn controls deadlines and authorization. The interaction manager rechecks contact identity before opening WhatsApp.
- `data/local` owns Room storage and transactional import from legacy SharedPreferences. Valid rows migrate independently. Rejected records remain recoverable.
- `speech`, `audio`, `backend` and `data/remote` handle provider choice, private temporary audio, cancellation and the paired HTTPS Retrofit client.
- `accessibility` and `adapter` handle the WhatsApp handoff and feedback. Automated tests use synthetic windows.
- `di` wires dependencies with Koin. The top-level `backend/` directory contains the optional Node service.

[Original audit](ENGINEERING_AUDIT.md) · [Changes by finding and remaining verification](ENGINEERING_REMEDIATION.md)
