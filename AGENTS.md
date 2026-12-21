# RegiBot Agent Rules

- **Always self-debug live via `adb` screenshot / `logcat` (or `scrcpy`)**: whenever investigating UI, gesture, classifier, gift, Rocket, or Fast Catch issues on the connected Android device, capture live screenshots and `adb logcat` output directly instead of guessing or asking the user to describe what is on screen.
- **Deploy APKs via `adb` Wi-Fi** when connected over wireless debugging (`adb install -r app/app/build/outputs/apk/debug/app-debug.apk`).
- **Preserve all Accessibility Services on reinstall**: Android may disable `ActionService` after `adb install -r`. Always read `settings get secure enabled_accessibility_services` first and append `:com.juancavr6.regibot/com.juancavr6.regibot.services.ActionService` without overwriting the user's other accessibility services.
- **Maintain 16 KB page-size compatibility** (Android 15–17): do not introduce 4 KB-aligned native `.so` dependencies (keep `play-services-mlkit-text-recognition:19.0.1`, LiteRT `1.4.2`, MediaPipe `1.4.0`).
- **Twilight warm-tint tolerance**: the test Pixel frequently runs Twilight (red/orange screen overlay). Calibrate all HSV thresholds against real Twilight screenshots and prefer OCR (`RocketOcrHelper`) or deterministic fallbacks over fragile raw RGB/narrow-hue checks.
- **Protect Shadow Pokémon, Master Balls & Lucky Eggs**: never run Fast Catch or switch Poké Balls on Shadow encounters (`inShadowEncounter`), never select `Master Ball`, and keep the friendship level-up guard active by default.
- **Hot-reloadable parameters**: expose throw/timing calibration values via `SettingsController` (reloaded every cycle) so tuning requires zero APK rebuilds.
- **Run unit tests before deploying**: run `./gradlew assembleDebug testDebugUnitTest --no-daemon` inside `RegiBot/app` to verify `PolicyUnitTest` passes.
