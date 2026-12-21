# Building BlockMC 0.0.1

Use JDK 21 for the build **and** local Android 16 Robolectric tests; Java/Kotlin application bytecode targets 17. Install the Android SDK platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or set `sdk.dir` in an untracked local.properties. The Gradle wrapper is pinned to 8.11.1 with a distribution SHA-256; source repository dependencies are fetched only at build time. No NDK, service account, API token, release key or default world is required.

```sh
sdkmanager "platforms;android-36" "build-tools;35.0.0"
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
# Optional, on an authorized disposable test device/emulator:
./gradlew :app:connectedDebugAndroidTest
```

The debug APK is in `app/build/outputs/apk/debug/`. Android package: `io.github.datahorizonmodz.blockmc`. Test with copies of worlds, **not** the only original. Compile-only or host results do not verify compatibility with a particular game version. API 36 physical-device/16 KB tests require a matching device or emulator.

**Codemagic:** the root YAML only defines a manual Android debug workflow; no automatic trigger, account connection, publishing or release signing. Before choosing to connect or run later, confirm the account has sufficient free minutes. Commands above work locally without a Codemagic account. No web preview workflow is necessary.

Official references: [Android Gradle Plugin 8.10](https://developer.android.com/build/releases/agp-8-10-0-release-notes), [Android 16 KB guidance](https://developer.android.com/guide/practices/page-sizes), [Gradle wrapper](https://docs.gradle.org/8.11.1/userguide/gradle_wrapper.html), [Codemagic Android configuration](https://docs.codemagic.io/yaml/building-a-native-android-app/).

Two additional integration cases are opt-in so regular builds do not download worlds: set `BLOCKMC_FIXTURE_MCWORLD` to a legally obtained local **.mcworld** for lossless archive round-trip. Set `BLOCKMC_QA_PARKOUR` to the local **extracted root** of the Mojang Parkour sample described in the QA report for its API 36 render check. The latter writes a local PNG under `app/build/reports/blockmc/`. Neither file nor path is bundled into the APK. Other core and UI tests use original synthetic test data.
