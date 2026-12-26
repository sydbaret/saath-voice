# Saath · साथ · সাথী

**A multilingual Android app and voice assistant for everyday phone tasks.**

Calling family should be as simple as saying a name. Saath is for people who know what they want to do on their phone but find English menus or unfamiliar screens hard to navigate.

## One task, two ways to get there

- **In the app**, choose a language, save the names your family uses at home and review what Saath can do. Large, visible controls let you confirm a call or stop it with a tap.
- **By voice**, tap the home-screen microphone or Quick Settings tile and say what you need. Saath looks for a saved contact and asks you to confirm before opening WhatsApp. You can answer aloud or tap the screen.

Use whichever feels easier at each step. The microphone listens only when you start a request or respond to a prompt.

## A family call in two languages

| Step | हिन्दी · Hindi | বাংলা · Bengali |
|---|---|---|
| Ask for a video call | रिशु को वीडियो कॉल करो। | রিশুকে ভিডিও কল করো। |
| Saath checks the name | रिशु को वीडियो कॉल करूँ? | রিশুকে ভিডিও কল করব? |
| Confirm | हाँ | হ্যাঁ |
| Cancel | नहीं | না |

If the name is unclear or the conversation changes before the call request, Saath stops. You can also ask it to find a chat without making a call.

## Try the Android app

Saath supports Hindi and Bengali on Android 10 or later. The first launch uses Bengali on a Bengali device and Hindi otherwise. Switch languages from the home screen. The selected language also applies to recognition and spoken prompts.

1. Add a contact using the name shown in WhatsApp. You can also save pronunciations, a relationship and nicknames. Contacts stay in the app’s local Room database.
2. Tap the microphone, the home-screen widget or the Quick Settings tile. Android will ask for microphone access if needed. Saath uses the phone’s speech recognition and text-to-speech services by default. The installed speech engine determines language availability and network use.
3. Say the action and the name. You can ask to find a contact, open a chat or request a voice or video call. Confirm the name and action by voice or on screen. Cancel if they are wrong.
4. To use WhatsApp navigation, enable Saath in Android Accessibility settings. The service looks for the visible WhatsApp contact picker, a single matching contact and the expected conversation. If any step is unclear, use WhatsApp manually.

WhatsApp controls vary by version and language. A successful call request means Saath tapped the matching call button. WhatsApp may ask for another confirmation. Live calls, microphone quality and screen compatibility still need physical-device testing. Camera, photo sharing, Maps, Photos and YouTube shortcuts remain outside the implemented command set.

## Build and verify

Use Android SDK platform 36 and JDK 17 or 21. Run these commands from the project root.

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
./gradlew build
```

The installable debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The release APK at `app/build/outputs/apk/release/app-release-unsigned.apk` requires signing before installation.

For the Compose tests, connect a disposable emulator with an empty Saath contact list and microphone permission initially denied. Run `./gradlew :app:connectedDebugAndroidTest`. These tests change the app language and exercise contact editing, search, deletion and permission denial. They do not place calls.

## Architecture

The Android project keeps one Gradle module, `:app`, under the `in.saath.voice` namespace.

- `ui` contains Compose Material 3 screens and ViewModels that expose StateFlow. The home screen and voice shortcuts use the same interaction manager.
- `domain` contains contact and command models, parsing, contact resolution and the voice interaction state machine. The manager checks the contact again at confirmation.
- `data/local` imports the two legacy SharedPreferences contact formats in a Room transaction. A migration marker prevents a later restart from restoring deleted contacts. A malformed import leaves the source in place.
- `data/remote` defines the Retrofit speech API. The Android speech adapters handle recognition, synthesis, cancellation and temporary audio cleanup.
- `accessibility` adapts Android window events to the WhatsApp navigation state machine. Automated tests simulate WhatsApp windows.
- `di` wires the app with Koin. The database and repository are shared. Each voice panel owns its session and playback resources.

## Optional Sarvam bridge

Saath uses Android speech by default. When you choose **Connect to Sarvam**, the local bridge can forward recordings of up to 30 seconds to [Saaras for transcription](https://docs.sarvam.ai/api-reference/speech-to-text/transcribe) and spoken prompts, including names, to [Bulbul for speech synthesis](https://docs.sarvam.ai/api-reference/text-to-speech/convert). The bridge does not sync your contact list.

1. Use Node.js 22 or later. Connect one Android device with USB debugging enabled and authorize it for ADB.
2. Stop any previous Saath bridge on port 4319. From the project root, run `cd backend && ./start.sh`. Enter your Sarvam API key at the hidden terminal prompt, or supply it through the server's `SARVAM_API_KEY` environment variable. Keep the key off the phone and out of source control.
3. Keep the terminal open. The script runs `adb reverse tcp:4319 tcp:4319` so the phone can reach the computer's loopback address. If ADB was unavailable, run that command once the device is connected.
4. In Saath settings, tap **Connect to Sarvam**. Reconnect after restarting the bridge because each process generates a new pairing credential.

Check `http://127.0.0.1:4319/health` on the computer. A true `speechAvailable` flag means a key is configured. Only a speech request checks account access and credits. If you run `node server.js` without a key, the flag is false, speech requests with a pairing credential return HTTP 503, and Saath keeps Android speech selected.

Run `npm test` in `backend/` to test both routes on temporary local ports with simulated Sarvam responses. The tests require no API key.
