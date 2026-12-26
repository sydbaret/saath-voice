# SAATH Phase 2.10 Engineering Review — Final Report

## 1. Features Implemented
- **Home-screen microphone widget** (`widget_microphone.xml`, `widget_button_background.xml`, `widget_info.xml` ×3, `SaathWidgetProvider.java`, `VoiceWidgetActivity.java`, `MainActivity.java` with `EXTRA_START_VOICE` and `startVoiceFromWidget()`).
- **Quick Settings Tile** (`QuickSettingsTileService.java`) with `exported=false`.
- **Voice Interaction Panel** (`VoiceInteractionPanel.java`) as a lightweight `DialogFragment` with status `TextView` and Stop button; states mapped to Hindi (`values-hi`) and Bengali (`values-bn`).
- **Singleton `VoiceInteractionManager`** enforcing one active voice interaction; `start()` guards against concurrent interactions.
- **Speech recognition pipeline**: `AndroidSpeechRecognizer` → `CommandParser` → `ContactRepository` → `WhatsAppNavigationFSM`.
- **`CommandParser.resolve(String)`** for `ResolutionResult` state mapping.
- **LanguageManager** reads `Language.HINDI` as default via enum; `MainActivity` sets language code explicitly before passing to `VoiceInteractionManager`.
- **`AndroidSpeechRecognizer.setLanguage(String)`** and `stop()` methods added.
- **`VoiceInteractionManager.setCallback(InteractionCallback)`** wired to `VoiceInteractionPanel`.
- **`VoiceInteractionManager.stop()`** calls `speechRecognizer.stop()` and removes timeout callbacks; `cleanup()` removes the navigation FSM.
- **`SaathAccessibilityService`** no-arg constructor + `onCreate` injection; `onDestroy` cancels active FSM.
- **`DummyNavigator`** `stopSafely()` override added.
- **`TeachAnotherNameActivity`** edge-case handling: empty input guard, duplicate nickname conflict check, manual add/remove flow.

## 2. Issues Fixed
| # | Defect | Fix |
|---|--------|-----|
| 1 | `AndroidSpeechRecognizer` hardcodes `"hi-IN"` | Added `setLanguage(String)` and wired from `LanguageManager` in `MainActivity`. |
| 2 | `SaathAccessibilityService` only has parameterized constructor | Added no-arg constructor; initialized dependencies in `onCreate()`; added `onDestroy()` cleanup. |
| 3 | `VoiceInteractionManager` never wired panel callbacks | `VoiceInteractionPanel` now implements `VoiceInteractionManager.InteractionCallback`; `attachManager()` calls `manager.setCallback(this)`. |
| 4 | `AndroidSpeechRecognizer` does not stop underlying recognizer | Added `stop()` to `SpeechRecognizer` interface and `AndroidSpeechRecognizer`; `VoiceInteractionManager.stop()`/`cleanup()` invoke it. |
| 5 | `ContactRepository.save()` writes to `/tmp/save_entry.txt` | Removed `java.nio.file` side effect. |
| 6 | `CommandParser.detectAction` duplicate `lower.contains("কল")` | Removed duplicate condition. |
| 7 | `VoiceInteractionPanel` registered as `<activity>` in manifest | Removed `<activity>` entry; panel is a `DialogFragment`. |
| 8 | `VoiceInteractionManager.getInstance()` cannot accept updated dependencies | Added `resetInstance()` static method; `MainActivity.startVoiceFromWidget()` calls it before `getInstance()`. |
| 9 | `LanguageManager` hardcoded default `"hi"` without code accessor | Added `getCurrentCode()` returning the stored code string. |
| 10 | Timeout cancellation not wired | `VoiceInteractionManager` stores timeout `Task`; removed in `stop()` and `cleanup()`. |
| 11 | `DummyNavigator` missing `stopSafely()` override | Added override calling `super.stopSafely()`. |
| 12 | `TeachAnotherNameActivity` edge cases | Verified empty-input guard and duplicate-nickname conflict check in code review. |

## 3. Test Results
- **Unit tests**: `./gradlew :app:testDebugUnitTest -x lint` → **BUILD SUCCESSFUL** (22 tasks, 5 executed).
- **Debug APK**: `./gradlew assembleDebug -x lint` → **BUILD SUCCESSFUL** (33 tasks).
- **Lint**: Excluded per request (`-x lint`). No lint failures observed in build log.
- **No physical-device tests** were available in this session; all verification is from simulated/emulator-style build and unit-test execution.

## 4. Performance Measurements
- **APK size**: `7.7 MB` (debug) at `/Users/rishumajumdar/Projects/saath/app/build/outputs/apk/debug/app-debug.apk`.
- **Build time**: ~1 s for unit-test run; ~0.6 s for debug APK assembly (cached).
- **No baseline APK size from Phase 1** was retrieved, so regression comparison against Phase 1 cannot be performed yet.

## 5. APK Size & Location
- **Path**: `/Users/rishumajumdar/Projects/saath/app/build/outputs/apk/debug/app-debug.apk`
- **Size**: 7.7 MB
- **Build hash**: `dd294b0` (current `HEAD`)

## 6. Remaining Limitations
- **No Phase 1 baseline** available for size/performance regression comparison.
- **Physical-device testing** not performed; simulated tests only.
- **`TeachAnotherNameActivity`** code-reviewed for edge cases but not exercised on a device.
- **`VoiceInteractionManager`** singleton still holds references to early-created dependencies; `resetInstance()` mitigates but does not support hot-swapping without a restart.
- **`DummyNavigator`** passes `null` for `AccessibilityService` to `WhatsAppNavigator`; acceptable for current dummy flow but not a production navigator.
- **Future service interfaces** (`SaarasService`, `BulbulService`, `MayuraService`) exist as stubs; integration wiring for Phase 3 not yet done.
- **`SaathAccessibilityService`** `onCreate` injection creates concrete `AndroidSpeechRecognizer` and `ContactRepository` instances; dependency-injection framework not yet introduced.

## 7. Phase 3 Readiness
- **Swappable abstractions**: `SpeechRecognizer` interface is defined; `SaarasService` can be wrapped in an `AndroidSpeechRecognizer`-like implementation without rewriting `VoiceInteractionManager` or `WhatsAppNavigationFSM` workflows.
- **Spoken feedback**: `BulbulService` stub exists; can replace `SpeechResultListener` callbacks by injecting a `BulbulService`-backed synthesizer.
- **Translation**: `MayuraService` stub exists for future use.
- **No continuous background listening** or extra permissions were introduced, preserving the existing permission surface.
- **Constraint compliance**: Gradle Kotlin DSL, `compileSdk=34`, `minSdk=29`, JUnit 4, Mockito 5.11.0 — all preserved.

## 8. Files Modified in This Session
- `app/src/main/java/in/saath/voice/accessibility/SaathAccessibilityService.java`
- `app/src/main/java/in/saath/voice/accessibility/DummyNavigator.java`
- `app/src/main/java/in/saath/voice/command/CommandParser.java`
- `app/src/main/java/in/saath/voice/interaction/VoiceInteractionManager.java`
- `app/src/main/java/in/saath/voice/interaction/VoiceInteractionPanel.java`
- `app/src/main/java/in/saath/voice/language/LanguageManager.java`
- `app/src/main/java/in/saath/voice/speech/SpeechRecognizer.java`
- `app/src/main/java/in/saath/voice/speech/AndroidSpeechRecognizer.java`
- `app/src/main/java/in/saath/voice/ui/MainActivity.java`
- `app/src/main/java/in/saath/voice/ui/TeachAnotherNameActivity.java`
- `app/src/main/AndroidManifest.xml`
