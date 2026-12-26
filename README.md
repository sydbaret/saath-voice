# Saath · साथ · সাথী

**A multilingual Android app and voice assistant for everyday phone tasks.**

Calling family should be as simple as saying a name. Saath is for people who know what they want to do on their phone but find English menus or unfamiliar screens hard to navigate.

## One task, two ways to get there

- **In the app**, choose a language, save the names your family uses at home and review what Saath can do. Large, visible controls let you confirm a call or stop it with a tap.
- **By voice**, tap the home-screen microphone or Quick Settings tile and say what you need. Saath opens the app in front of you, looks for the right contact and asks before calling. You can answer aloud or tap the screen.

Use whichever feels easier at each step. The microphone listens only when you start a request or respond to a prompt.

## A family call in two languages

| Step | हिन्दी · Hindi | বাংলা · Bengali |
|---|---|---|
| Ask for a video call | रिशु को वीडियो कॉल करो। | রিশুকে ভিডিও কল করো। |
| Saath checks the name | रिशु को वीडियो कॉल करूँ? | রিশুকে ভিডিও কল করব? |
| Confirm | हाँ | হ্যাঁ |
| Cancel | नहीं | না |

If the name is unclear or the chat changes before confirmation, Saath is designed to stop. You can also ask it to find a chat without making a call.

## Everyday tasks

- Find a saved WhatsApp contact by name or nickname.
- Start a WhatsApp voice or video call after confirmation.
- Open the photo picker. You choose the photo, check the recipient and tap **Send** in WhatsApp.
- Open the camera, Google Maps, Google Photos or YouTube.

## Language support

Hindi and Bengali are the first languages in the prototype. It includes spoken commands, voice replies and on-screen prompts in both languages. Some setup instructions are still in English.

The goal is to support more Indian languages across the **whole experience**. For each language, that means translating the app’s controls and guidance, recognizing everyday speech and family nicknames, and testing spoken confirmations, cancellations and error messages with native speakers.

## How it works

The prototype uses Android speech services by default. An optional Sarvam integration uses **Saaras v4** to transcribe requests and replies, and **Bulbul v3** to read back the contact’s name and call type. This mode currently requires a computer connected over USB. Short voice clips and confirmation text go to Sarvam through the computer.

WhatsApp navigation requires explicit permission to use an Android Accessibility Service. Saath follows a limited set of steps on the visible screen. It does not handle payments, PINs or one-time passwords.

## Project status

Saath is an early prototype for the **Sarvam Year-End Hackathon · Call Family More** track. The Android build and local tests pass. Live speech recognition and WhatsApp navigation still need end-to-end testing on a physical phone.

## Architecture & Sarvam Integration

### Pipeline
1. **VoiceInteractionManager** receives audio via `AudioRecorder` → `SpeechRecognizer`.
2. **CommandParser** parses the transcript into an `InterpretedCommand` and resolves a `Contact` via `ContactRepository` / `ContactResolver`.
3. **ConfirmationParser** asks the user to confirm before action.
4. On confirmation, **WhatsAppNavigationFSM** drives the accessibility-based WhatsApp flow.
5. **BackendClient** talks to `127.0.0.1:4319` over HTTP for Sarvam APIs.
   - `SaarasSpeechRecognizer` (provider `saaras`) uses `saaras:v4` in `transcribe` mode via `speechToTextMultipart`.
   - `BulbulSpeechSynthesizer` (provider `bulbul`) uses `bulbul:v3` via `textToSpeechBulbul`.
6. **AudioPlaybackManager** plays synthesized speech and cleans up temp WAV files on completion.

### Setup
1. Ensure the backend server is running on `127.0.0.1:4319` and reachable from the Android device.
2. Grant microphone and accessibility permissions.
3. Build: `rm -rf .gradle build && ./gradlew clean assembleDebug`
4. Install the generated APK (`app/build/outputs/apk/debug/app-debug.apk`).

### Backend requirements
- HTTP server at `http://127.0.0.1:4319`.
- Endpoints: `/health`, `/pairing-credential`, `/speech-to-text`, `/text-to-speech`.
- No API keys leave the backend; the Android app sends an `X-Pairing-Credential` header.
- Network must be available; the app checks connectivity via `ConnectivityManager`.

### Known limitations
- WhatsApp navigation is a prototype using accessibility-node scanning; it does not handle dynamic UI changes or deep link failures.
- Speech recognition falls back to Android ASR when `saaras` is unavailable.
- Synthesis uses a single temp WAV file in cache; cleanup relies on `MediaPlayer` completion.
- E2E on physical devices (Hindi/Bengali) is not yet validated; no emulator or device is currently attached.
- Diagnostics log provider, model, language, response time, request status, and aggregate usage to Logcat (no PII, keys, or raw transcripts).

### Implemented vs planned
| Feature | Status |
|---|---|
| Hindi/Bengali spoken commands | Implemented |
| Sarvam Saaras v4 transcription | Implemented |
| Sarvam Bulbul v3 synthesis | Implemented |
| WhatsApp contact search & open chat | Implemented |
| Contact resolution by relationship | Implemented |
| Confirmation FSM with retry | Implemented |
| Accessibility-based WhatsApp navigation | Implemented (prototype) |
| Quick Settings tile & home-screen widget | Implemented |
| Settings / disconnect / unpair | Implemented |
| E2E on physical device | Planned / blocked |
| Multi-language expansion beyond Hindi/Bengali | Planned |
| LLM-based contact matching | Not in scope (Phase 4) |
