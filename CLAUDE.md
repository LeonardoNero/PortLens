# PortLens (J1939 bus monitor for Android)

An Android app for reading, decoding, displaying and debugging a J1939 vehicle bus, built for Daniel. It is used mostly on his phone (Samsung, arm64), on school buses (IC Bus / International CE, Cummins), through a NEXIQ USB-Link 2 over Bluetooth. It can also transmit: Playground sends, module emulation, switch packs, and clearing codes, all behind a safety gate.

Start with `docs/handoff/README.md`. It indexes the full handoff set.

## Rules that are not negotiable

- **Never commit or redistribute NEXIQ files.** That covers the driver `.so` files, `.ini` files, firmware and SDK headers. They are proprietary (IDSC copyright, no license file). They live in gitignored `app/src/main/jniLibs/` and `app/src/main/assets/nexiq/`. Do not paste SDK header text into the repo either.
- **Keep the repo private** (GitHub `LeonardoNero/PortLens`).
- **Transmit safety stays on by default.** Read `docs/handoff/03-transmit-safety.md` before touching anything that sends. Daniel: "dont want to break anything."
- **Ask before anything that cannot be undone on a truck.** Code reading and harmless requests (such as diagnostic requests from SA 249) need no confirmation.
- **Write tests first** for model and decoder code. The suite is JVM-only (JUnit4) and has 255 tests as of 0.5.1.

## Build, test, install

```
# from the repo root, with Android Studio's JDK
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb -s R5CW1297VBK install -r app/build/outputs/apk/debug/app-debug.apk
```

Without the NEXIQ files present the app builds and runs, but the adapter data source fails to load its driver. The simulator works everywhere, including the x86_64 emulator. See `docs/handoff/02-build-and-install.md`.

## Where things are

- Kotlin: `app/src/main/java/com/j1939monitor/`
- JNI bridge (plain C): `app/src/main/cpp/nexiq_bridge.c`
- Tests: `app/src/test/java/com/j1939monitor/`
- Plans, rulings and deferred items from the build: `docs/superpowers/plans/`

## Commits

Bump `versionName` in `app/build.gradle.kts` for each build that goes on the phone. Commit messages use `feat:` / `fix:` / `chore:` prefixes.
