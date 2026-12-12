# Build and install

## Toolchain (Daniel's Windows PC)

- **JDK:** Android Studio's JBR. Set `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`.
- **Android SDK:** `%LOCALAPPDATA%\Android\Sdk`. adb is at `platform-tools/adb.exe`.
- **NDK and CMake:** AGP installs NDK 27.2.12479018 and CMake 3.22.1 automatically on the first native build.
- **`local.properties`:** holds `sdk.dir`. It is gitignored.

## NEXIQ driver setup (one time, not in git)

The SDK is at `C:\Users\abran\Downloads\RP1210_Mobile_Native_Android_SDK`. Copy these files into the gitignored folders:

| From the SDK | To |
|---|---|
| `libnuln2r32.so`, `libc++_shared.so` (arm64-v8a) | `app/src/main/jniLibs/arm64-v8a/` |
| the same two files (armeabi-v7a) | `app/src/main/jniLibs/armeabi-v7a/` |
| `nuln2r32.ini`, `nuln2r32_internal.ini`, `usbl2map.ini`, `USBL2Diag.ini`, `connect_utility.ini` | `app/src/main/assets/nexiq/` |

Notes on these files:
- At runtime the app copies `assets/nexiq` to `filesDir/nexiq` and points the driver there with `Ioctl 0x102`.
- The driver exists only as arm builds, so the adapter works only on a physical phone. The x86_64 emulator runs the simulator only.
- Both driver libraries are already 16 KB page aligned. Only the bridge needed the linker flag.
- **Do not** take the SDK sample's address claim at connect. Reading is listen-only.

## Build and test

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

To count the tests that ran:

```
python -c "import glob,re;print(sum(int(re.search(r'tests=\"(\d+)\"',open(f).read()).group(1)) for f in glob.glob('app/build/test-results/testDebugUnitTest/*.xml')))"
```

## Install

Run these in Git Bash, so `MSYS_NO_PATHCONV=1` stops path mangling:

```
export MSYS_NO_PATHCONV=1; AD="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
$AD devices                       # phone R5CW1297VBK, emulator emulator-5554
$AD -s R5CW1297VBK install -r app/build/outputs/apk/debug/app-debug.apk
$AD -s R5CW1297VBK shell dumpsys package com.j1939monitor | grep versionName
```

Rules for the phone:
- Install only while it is plugged in.
- Never unlock it or drive its UI without Daniel's say-so.
- If the adapter is connected on the phone, a UI test there can send onto a real truck. Do UI checks on the emulator instead.

## Checking the UI on the emulator

1. Launch the app: `shell monkey -p com.j1939monitor -c android.intent.category.LAUNCHER 1`.
2. Read the screen with `uiautomator dump`, then `cat` the XML.
3. Tap with `input tap x y`, using the centre of the node's `bounds`.
4. Take screenshots with `exec-out screencap -p > file.png`.

Two things to plan around:
- Transmit tests have to start within the simulator's first 60 s, while the vehicle is parked.
- To check landscape, set `settings put system user_rotation 1`, with `accelerometer_rotation` set to 0.

## Git

- The remote is `origin`, `https://github.com/LeonardoNero/PortLens.git` (private).
- The local branch `build/app` tracks `origin/main`.
- Git Credential Manager uses browser sign-in, and the login is cached.
