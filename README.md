# Zworld

2D territory conquest game for Android (Kotlin, no extra libraries).

- Tap land next to your border to attack. The % chips set how many of your troops go.
- Troops and gold grow with your territory. Build a **City** (+max troops), **Factory** (+gold) or **Post** (defends nearby land).
- Own 80% of the land to win. 11 bots play against you.

Build: `./gradlew assembleDebug` (needs the Android SDK; set `sdk.dir` in `local.properties`).
APK: `app/build/outputs/apk/debug/app-debug.apk`. Tests: `./gradlew testDebugUnitTest`.
