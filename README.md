![logo](docs/images/logo02.png)

[![Platform](https://img.shields.io/badge/platform-android-green.svg)](http://developer.android.com/index.html)
[![API](https://img.shields.io/badge/API-30--37-darkgreen.svg?style=flat)](https://developer.android.com/about/versions/17)
[![16KB](https://img.shields.io/badge/16KB%20page%20size-ready-brightgreen.svg?style=flat)](https://developer.android.com/guide/practices/page-sizes)
[![Maintainer](https://img.shields.io/badge/maintainer-omlet05%2FRegiBot-blue.svg?style=flat)](https://github.com/omlet05/RegiBot)
[![X](https://img.shields.io/badge/X-@lobetm05-darkblue.svg?style=flat)](https://x.com/lobetm05)

## Introduction
RegiBot is a tool designed to simulate basic actions in Pokemon GO using computer vision and Accessibility permissions.

- [Demo video](https://youtu.be/vDXfKY8P7DU)


- [Download APK](https://github.com/omlet05/RegiBot/releases) (Android 17 / API 37 build)
- [Source code (maintained by omlet05)](https://github.com/omlet05/RegiBot) — originally created by [Juancavr6/RegiBot](https://github.com/Juancavr6/RegiBot)

<img src="docs/images/demo.gif" alt="Demo gif" width="300">


---

## Requirements

- **Minimum Android version**: <ins>11.0</ins> (API 30) — tested up to **Android 17 (API 37)**  
- **16 KB page size**: native libraries are 16 KB-aligned, so the app launches on Android 15+ devices with 16 KB pages (no more "app isn't 16-KB-compatible" popup)  
- **Architecture**: armeabi-v7a / arm64-v8a / x86  
- **Requested permissions**:  
  - Accessibility  
  - Display over other apps  
- **Languages**: English, Español, Français  

> ⚠️ **Note:** The app is not compatible with emulators using *x86_64* architecture.

---

## Building from source

- JDK **17+**, Android SDK with **platform 37** and build-tools 37  
- `git clone` then `git lfs pull` (the `.tflite` models are stored in Git LFS)  
- `./gradlew assembleDebug` (or `assembleRelease`)  
- Toolchain used for the Android 17 build: AGP **9.1.1**, Gradle **9.3.1**, `compileSdk 37`, `targetSdk 37`  
- Native deps: `com.google.mediapipe:tasks-vision:1.4.0` and `com.google.ai.edge.litert:litert:1.4.2` (16 KB-aligned)

---

## Installation Recommendations

Before installing, make sure to enable the *"Install from unknown sources"* option on your Android device.

- **Enable Accessibility**: 
Accessibility permissions are strictly required, as they are what allow the app to perform actions on the screen.  
If the Accessibility toggle is blocked, you’ll need to **enable restricted settings** first.

- **Enable Restricted Settings**:  
  This option is usually required in order to activate Accessibility for the app. While it may vary depending on the device, it can generally be enabled like this:

    -   Settings > Apps > RegiBot > ︙ > Allow restricted settings
    
> ⚠️ On Android 15, this option may not be accessible on certain devices.
 This [Reddit post](https://www.reddit.com/r/accessibility/comments/1idl3gb/how_to_enable_accessibility_permission_for/) provides some insight on the issue.




---

## Usage 

If the necessary permissions are granted (you can check this from the app under **More > Permissions**), you're ready to start the bot.

- When you tap **START**, wait for the play button (▶) to appear in the floating menu.  
❗Before pressing it:  
 **Make sure you're not on a loading screen or outside of Pokemon GO, or the bot may start performing actions on your screen!**
 Ideally, wait until you're on the **map screen**.

- Keep in mind that the app may get stuck on screens that are not typically part of the capture/spin PokeStops flow.  
**Examples of screens the app is (probably) not able to handle properly:**
![Unhandled examples](docs/images/examples.jpg)


## Parameters
**There's no need to change any setting by default**, but in certain situations, some adjustments may be useful:

- **Priority Order**:  
  You can enable/disable Pokemon catching or PokeStop spinning, or reorder them to set priority.  
  *RocketStops are handled separately, as the model tends to confuse them frequently.*

- **Fast Catch**:  
  Uses the classic fast-catch technique to speed up encounters.  
  If you're experiencing issues or prefer to ensure successful catches, you can disable this — the bot should still be able to catch normally.

- **Throw Power Boost**:  
  Applies a percentage-based correction to the calculated throw strength.  
  Since the distance to Pokemon is inferred only from 2D visual data, throw generalization can be tricky.  
  For distant Pokemon, applying a boost is often the easiest way to ensure successful throws.

- **Preset Pokeball Position**:  
  By default, the bot taps the Pokeball using screen-relative coordinates during encounters (since its position is usually fixed).  
  However, if this does not align correctly, you can disable this option to allow dynamic detection of the Pokeball.  
  *You can also enable the option to save the detected position once it's found, which improves speed in future encounters.*


The **Parameters** section is primarily intended for testing and experimental configurations:

- **Cycle Interval**:  
  Defines the pause after each action to control the speed of iteration. A higher value slows down the bot's execution pace.

- **Results per Inference**:  
  Sets the maximum number of results evaluated per detection cycle.  
  Increasing this can help in scenarios where you want to ignore the most common object — for example, when there are many Pokemon on-screen but you're only targeting PokeStops.

- **Throw Power Boost (%)**:  
  Specifies the percentage by which the calculated throw power is increased when *Throw Power Boost* is enabled. 
  ❗Be careful not to raise this value too much! While it can be fun to see the PokeBall shoot off dramatically, excessively high values may result in on-screen actions that are too fast to execute properly.

- **Thresholds**:  
  Minimum confidence levels required for a detection to be considered valid.  
  Tweaking these can help if the bot gets stuck on certain tasks or struggles with detection accuracy.

---

## Gifts (send & open)

The bot can automatically handle daily gifts on the friends list:

- **Gifts**: master toggle for the gift automation  
- **Never level up friendship**: enabled by default. Before sending or opening a gift, the bot checks the friend's friendship hearts and **skips the interaction if it would cross a friendship level** (3,000 / 10,000 / 50,000 / 100,000 / 150,000 XP), so you can trigger the level-up yourself with a **Lucky Egg** for double XP.  
- Daily limits are respected automatically: max **100 gifts sent** and **30 gifts opened** per day, one gift per friend per day.  

> ⚠️ The gift feature relies on the `friendsScreen` / `friendProfileScreen` classes of the screen classifier and on a `model_detector_friendship.tflite` detector (friendship hearts, gift buttons). Until those models are trained/updated, the feature stays safely disabled.

---
- Maintained and continued by **omlet05** ([GitHub](https://github.com/omlet05/RegiBot) · [X @lobetm05](https://x.com/lobetm05)). Originally created by **Juancavr6** ([Juancavr6/RegiBot](https://github.com/Juancavr6/RegiBot)).

If you'd like to support the continued development:

[![ko-fi](https://www.ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/omlet05)












---
