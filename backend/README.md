# Saath local speech bridge

This optional bridge connects one user-approved Android phone to Sarvam. Android speech works without a bridge. Only the computer needs the Sarvam subscription key.

## Set up the computer

Use Node.js 22 or later, OpenSSL 3 or later, and Android platform-tools (adb) on macOS or Linux. Run `npm ci --ignore-scripts` in this directory after checkout. Use `npm test` for offline simulated provider tests. These tests never read the configured API key.

Store **only the key on one line** in `~/.config/saath/sarvam-api-key.txt` in plain text. Do not add quotes, a variable name or a second line. Keep it out of Git, shared folders, chat, and the phone. On a new computer, prepare an empty file with owner-only access before opening it in your text editor.

```sh
umask 077
mkdir -p "$HOME/.config/saath"
touch "$HOME/.config/saath/sarvam-api-key.txt"
chmod 600 "$HOME/.config/saath/sarvam-api-key.txt"
```

The server rejects a linked or shared file, a file owned by another user and malformed values. An explicitly exported SARVAM_API_KEY takes precedence for managed deployments. No .env file is loaded. An existing server must be restarted after a key change.

## Connect

1. Run `./start.sh --check`. Without spending credits this checks for an occupied or incompatible port and reports configuration readiness. A configured key still needs a live speech operation to verify subscription access.
2. Connect one trusted Android phone with USB debugging enabled and authorize the computer. For several attached devices use the intended ANDROID_SERIAL. Run `./start.sh`. On macOS you can instead double-click **Start-Saath.command** and type `usb` in that terminal after connecting the phone. On Linux run `./start.sh --local` for the same interactive workflow.
3. In Saath settings choose **Saath-bridge.txt** from Downloads. This is a public certificate created by the running computer. Do not choose the API key file or install a system-wide certificate. Use only the copy from the computer you just authorized.
4. Type the eight-digit code shown in that terminal into the app and connect. Each code expires after five minutes or five failed attempts, and works once. Press Enter in the terminal to issue another. Never send a code to someone else.
5. Keep the terminal open. Disconnect revokes the session while retaining the public certificate in memory. Unpair also forgets the certificate. A session expires after one hour, pairing a new client revokes the previous session, and typing `revoke` in the terminal ends active access. Ctrl+C stops the server. If the computer restarts the service, type `usb` and pick the new certificate and code. Disable USB debugging when done.

The server listens on HTTPS 127.0.0.1 port 4319. ADB reverse forwards that same loopback port. The client validates the selected certificate and loopback hostname, with no redirect or proxy. The service does not print pairing codes on non-interactive output. Speech routes require a session, and never accept the subscription key as an alternative local credential. This is a single-computer development setup. Avoid public port forwarding.

| Protocol 2 route | Behavior |
|---|---|
| GET /health | Status, protocol version and whether the server has configuration. No provider call. |
| POST /pairing-credential | Redeems a one-time X-Pairing-Code over the pinned HTTPS channel. |
| GET /session | Checks authorization without submitting voice data. |
| DELETE /session | Revokes the current token and aborts pending work. |
| POST /speech-to-text | Mono 16 kHz PCM16 WAV, up to 30 s. Returns a transcript. |
| POST /text-to-speech | Bulbul v3 WAV, one prompt per request. Returns base64 audio. |

The bridge forwards only the approved speech fields to [Saaras](https://docs.sarvam.ai/api-reference/speech-to-text/transcribe) and [Bulbul](https://docs.sarvam.ai/api-reference/text-to-speech/convert). Recordings and spoken prompts can include personal names. It does not send accessibility trees or upload a contact book. The local limit is ten speech requests per minute. A 401 requires pairing again. A 402 indicates provider credit trouble, 403 may indicate model or subscription access, and 429 indicates throttling. The app distinguishes local from provider throttling. There is no automatic retry of billable audio. Cancelling work cannot undo upstream processing already performed.

## Verification

- `npm test` runs the server suite against an injected transport.
- `npm run verify:live` explicitly spends credits on one short Hindi synthesis and its transcription. Requires FFmpeg, the private key, and network access. It uses a fresh local TLS service, generated audio and no user data. Neither the default tests nor app startup run this check.
- For the full Android contract, use a disposable emulator with no existing Saath data. From the project root, choose its serial and run the commands below. A temporary TLS server and an ADB reverse on test port 44319 use an isolated synthetic provider. The script requires an emulator serial, rejects an existing reverse on that port and removes its own mapping.

```sh
./gradlew -PbridgeContract :app:assembleDebug :app:assembleDebugAndroidTest
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
node backend/tests/verify-android.js "$ANDROID_SERIAL"
```
