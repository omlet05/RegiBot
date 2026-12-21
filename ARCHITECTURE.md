# RegiBot Architecture

RegiBot is an Android automation tool for Pokémon GO built on on-device computer vision (**MediaPipe Tasks Vision**, **LiteRT**, and **Play Services ML Kit Text Recognition**), Android Accessibility gesture dispatch (`AccessibilityService`), and a floating overlay controller. This fork (`omlet05/RegiBot`, upstream `Juancavr6/RegiBot`) targets Android 11–17 (API 30–37) with 16 KB page-size aligned native libraries, deadlock-free `CountDownLatch` gesture orchestration, live hot-reloaded throw calibration, Ball & Berry OCR selection, Lucky Egg-safe Gift automation, and Team GO Rocket combat automation.

---

## 1. High-Level Subsystem Architecture

```mermaid
graph TD
    App["com.juancavr6.regibot (Application Shell)"]

    subgraph UI_Layer["UI Layer (Activities, Fragments & Adapters)"]
        Main["MainActivity & NavigationActivity"]
        Perms["PermissionActivity & WebviewActivity"]
        Home["HomeFragment (Toggles, Ball/Berry & Shield Spinners)"]
        Params["ParamsFragment (Live Throw Height/Duration Sliders)"]
        More["MoreFragment (Permissions & Crash Viewer)"]
        PriorityAdapter["RecyclerAdapterMenuPriority & UIActionElement"]
    end

    subgraph Control_Layer["Controller & Policy Layer"]
        SettingsCtrl["SettingsController (Hot-Reload Facade)"]
        SettingsProvider["SettingsValuesProvider (SharedPreferences)"]
        EncounterPolicy["EncounterPolicy (Ball & Berry Rules + Master Ball Guard)"]
        GiftPolicy["GiftPolicy (Daily Quotas & Lucky Egg Level-Up Guard)"]
        RocketPolicy["TeamRocketPolicy (EN/FR Taunts, Counters & Shield Policy)"]
    end

    subgraph Service_Layer["Android Services"]
        FloatingSvc["FloatingMenuService (Draggable Overlay + Keep Screen On)"]
        ActionSvc["ActionService (AccessibilityService Singleton)"]
    end

    subgraph Execution_Layer["Execution & Vision Engine"]
        Looper["ActionLooper (CountDownLatch Background Loop)"]
        ModelHandler["ModelHandler (LiteRT Classifier / MediaPipe Detectors / Predictor)"]
        FriendshipAn["FriendshipAnalyzer (HSV Friends, Hearts & Postcard)"]
        RocketAn["RocketAnalyzer (HSV Dialogue, Party, Charged Moves & Shield)"]
        OcrHelper["RocketOcrHelper (ML Kit Text Recognition + Line Locator)"]
        Assets["assets/ (.tflite Models & labels_classifier.txt)"]
    end

    subgraph Utils_Layer["Utilities"]
        CrashLogger["CrashLogger (50-Entry Ring Buffer & Crash File)"]
        CustomUtils["CustomUtils (Tap & Pokéball Geometry Guards)"]
        DialogHelper["DialogHelper"]
    end

    subgraph ML_Pipeline["Offline ML Pipeline (ml-training/)"]
        Capture["capture/capture.sh (adb screenshots)"]
        TrainCls["train/train_classifier_custom.py & train_classifier.py"]
        TrainDet["train/train_detector.py (YOLOv8)"]
    end

    App --> UI_Layer
    Home --> PriorityAdapter
    UI_Layer --> SettingsCtrl
    UI_Layer --> FloatingSvc
    UI_Layer --> ActionSvc
    UI_Layer --> DialogHelper

    FloatingSvc -->|"pause / resume / destroy"| ActionSvc
    ActionSvc -->|"single-thread lifecycle & Screenshots / Gestures"| Looper
    Looper -->|"hot-reload per cycle"| SettingsCtrl
    SettingsCtrl --> SettingsProvider
    Looper --> EncounterPolicy
    Looper --> GiftPolicy
    Looper --> RocketPolicy
    Looper --> ModelHandler
    Looper --> FriendshipAn
    Looper --> RocketAn
    Looper --> OcrHelper
    ModelHandler --> Assets
    Looper --> CrashLogger
    Looper --> CustomUtils

    TrainCls -.->|"exports model_classifier_screen_v6.tflite"| Assets
    TrainDet -.->|"optional model_detector_friendship.tflite"| Assets
    Capture --> TrainCls
    Capture --> TrainDet
```

---

## 2. Module & Package Directory Map

| Layer | Path | Component | Key Responsibilities |
| :--- | :--- | :--- | :--- |
| **Application** | `app/app/src/main/java/.../regibot/` | `RegibotApplication` | Application entry point and `CrashLogger` initialization. |
| **UI Layer** | `.../regibot/` | `MainActivity`, `NavigationActivity` | Host navigation container, bottom navigation bar, and app launch flow. |
| | `.../regibot/` | `PermissionActivity`, `WebviewActivity` | Overlay (`SYSTEM_ALERT_WINDOW`) and Accessibility permission setup; embedded documentation viewer. |
| | `.../ui/fragment/` | `HomeFragment` | START/STOP button (with safe service-binding guard), Pokémon GO launcher, draggable priority list, catch switches (`fastCatch`, `throwBoost`, `fixedPokeball`, `saveCoords`), **Ball & Berry spinners**, Gift master + sub-switches (`giftOpen`, `giftSend`, `giftPin`, `friendshipGuard`), and Team GO Rocket toggle + Shield Policy spinner. |
| | `.../ui/fragment/` | `ParamsFragment` | Live hot-reloaded tuning: `throw_height_pct` (20–80%, default `54%`), `throw_duration_ms` (100–600 ms, default `180 ms`), cycle interval, wait timeout, max results, throw power boost, and ML confidence thresholds. |
| | `.../ui/fragment/` | `MoreFragment` | Permissions status shortcuts and latest crash report viewer. |
| | `.../ui/adapter/` | `RecyclerAdapterMenuPriority` | Priority ordering and enable/disable switches for `pokestop`, `pokemon`, and `rocket_pokestop`. |
| **Controller & Policies** | `.../controller/` | `SettingsController` | Thread-safe in-memory facade reloaded every cycle; exposes `getPriorityObjectList()`, encounter/gift/rocket toggles, and ML matchers. |
| | `.../controller/` | `SettingsValuesProvider` | `SharedPreferences` persistence layer, Gson priority list serialization, and calibrated defaults. |
| | `.../controller/` | `EncounterPolicy` | `BallType` (`DEFAULT`, `POKE_BALL`, `GREAT_BALL`, `ULTRA_BALL`) and `BerryType` (`NONE`, `RAZZ`, `PINAP`, `NANAB`, `GOLDEN_RAZZ`, `SILVER_PINAP`) EN/FR OCR matchers. Explicitly blocks `Master Ball` and separates plain vs Golden/Silver berries. |
| | `.../controller/` | `GiftPolicy` | Pokémon GO friendship XP thresholds (`3k / 10k / 50k / 100k / 150k`), Lucky Egg-safe `wouldLevelUp()` guard, and persisted daily counters (`100` sent / `30` opened). |
| | `.../controller/` | `TeamRocketPolicy` | EN/FR taunt rules (all 18 types + Snorlax + Decoy + Arlo/Cliff/Sierra/Giovanni), apostrophe-safe `normalizeOcrText()`, `recommendedCounters()`, whole-word `partyNameMatchesCounters()`, `buildCounterSearchQuery()`, and `shouldUseShield()`. |
| **Services** | `.../services/` | `FloatingMenuService` | Draggable `TYPE_APPLICATION_OVERLAY` widget (`TOP | START`, `x=24, y=320` clear of Friends tabs, `FLAG_KEEP_SCREEN_ON`), `isAttachedToWindow()` safety, `modelsReady` race guard, and null-safe `ACTION_SCREEN_OFF` / destroy handling. |
| | `.../services/` | `ActionService` | Synchronized singleton `AccessibilityService` preventing duplicate `ActionLooper` threads, exposing `WindowMetrics`, `takeScreenshot`, `dispatchGesture`, and `GLOBAL_ACTION_BACK`. |
| **Execution** | `.../executor/` | `ActionLooper` | Resilient `CountDownLatch`-based background loop (`volatile isRunning/isPaused`, zero busy-spin when paused, Android 17 `380 ms` screenshot rate-limit guard, real `long` PokéStop cooldowns, `continueStroke()` Fast Catch, OCR Ball/Berry selection, Gifts & Rocket state machines). |
| **ML & Vision** | `.../ml/` | `ModelHandler` | MediaPipe `ObjectDetector` (with `assetExists()` guard for optional models), LiteRT `Interpreter` predictor, and `Classifier` with direct LiteRT MobileNetV2 `[-1, 1]` fallback reusing pre-allocated `int[]` + direct `ByteBuffer` (zero per-frame native allocations). |
| | `.../ml/` | `FriendshipAnalyzer` | Twilight-tolerant HSV analyzer for friends list gift icons, 5-heart profile fill ratio & Lucky Egg guard, active `CADEAU` button, postcard detection (`isGiftSendOrOpenScreen`), pin button, action pill, and rapid `X` skip target. |
| | `.../ml/` | `RocketAnalyzer` | Twilight-tolerant HSV detectors for Rocket dialogue (male & female Grunt chest `R` `x=[0.30..0.78]` + green `COMBAT` button), Rocket party screen, Rocket reward screen (`SAUVER LE POKÉMON`), 3-slot ready Charged Move detector (`0.30w / 0.70w / 0.50w` inner disc + bright white move label text), pink-hexagon Protect Shield detector (`y=0.845h`), and universal charged bubble sweep path. |
| | `.../ml/` | `RocketOcrHelper` | Synchronous Play Services ML Kit Text Recognition helper (`recognizeRegion`, `recognizeTaunt`, and bounding-box `findMatchingTextRect` for Ball/Berry drawers, gift action pills, and party titles). |
| **Utilities** | `.../utils/` | `CrashLogger` | Thread-safe 50-entry breadcrumb ring buffer and persistent crash report writer (`files/crashes/lastest_crash.txt`). |
| | `.../utils/` | `CustomUtils` | Label sanitization (`trimAll`), bottom nav bar guard (`0.045f` height in `isValidSectionForTap`), and proportional Pokéball band validation (`0.18f` height). |
| **Tests** | `app/app/src/test/.../regibot/` | `PolicyUnitTest` | JVM unit tests covering EN/FR Rocket taunts (including contractions), whole-word party counter matching, shield policies, Gift XP guards, and Ball/Berry OCR matching + Master Ball rejection. |
| **Offline ML** | `ml-training/` | `capture/`, `train/`, `dataset/` | Local `adb` capture script, Keras MobileNetV2 classifier trainer (`train_classifier_custom.py`), YOLOv8 trainer, and labeled screenshot datasets (gitignored). |

---

## 3. Data Storage, Settings & State

RegiBot is fully offline. All persisted settings use Android **`SharedPreferences`** (`PreferenceManager.getDefaultSharedPreferences`) and internal crash logs.

```mermaid
erDiagram
    SharedPreferences ||--o{ PriorityItem : "JSON list (Gson)"
    SharedPreferences ||--|| BotSettings : "hot-reloaded per cycle"
    SharedPreferences ||--|| GiftCounters : "daily rollover"
    InternalStorage ||--o{ CrashReport : "latest crash"

    BotSettings {
        boolean fast_catch "default true"
        boolean fixed_pokeball "default true"
        boolean throw_boost "default true"
        boolean save_coords "default false"
        string ball_type "DEFAULT | POKE_BALL | GREAT_BALL | ULTRA_BALL"
        string berry_type "NONE | RAZZ | PINAP | NANAB | GOLDEN_RAZZ | SILVER_PINAP"
        int throw_height_pct "default 54% (20..80)"
        int throw_duration_ms "default 180ms (100..600)"
        int cycle_interval "default 600ms (120ms in Rocket battle)"
        int wait_timeout "default 5000ms"
        boolean gifts_enabled "default false"
        boolean gift_open "default true"
        boolean gift_send "default true"
        boolean gift_pin "default true"
        boolean friendship_guard "default true"
        boolean rocket_battle_enabled "default false"
        string rocket_shield_policy "ALWAYS | LEADERS_ONLY | NEVER"
    }

    PriorityItem {
        string id PK "pokestop | pokemon | rocket"
        boolean enabled
    }

    GiftCounters {
        string gift_day "yyyy-MM-dd"
        int gift_sent_today "max 100/day"
        int gift_opened_today "max 30/day"
    }

    CrashReport {
        string file "files/crashes/lastest_crash.txt"
        string deviceInfo "brand, model, sdk"
        string breadcrumbs "last 50 events"
        string stacktrace
    }
```

- **Hot-Reloaded Settings**: `ActionLooper` calls `controller.reloadAllValues()` at the start of every cycle so slider changes (`throw_height_pct`, `throw_duration_ms`), Ball/Berry changes, and switches apply immediately with zero APK rebuild.

---

## 4. ML, Vision & Automation Subsystems

```mermaid
flowchart TD
    Capture["captureScreenBlocking()<br/>(CountDownLatch + 380ms Android 17 rate-limit)"] --> Bitmap["Bitmap (ARGB_8888)"]

    Bitmap --> GiftCheck{"Gifts Enabled?<br/>HSV Postcard / Friend Hearts"}
    GiftCheck -->|"Postcard"| GiftOCR["OCR Pill (OUVRIR vs ENVOYER)<br/>Quota Check -> Pin -> Tap -> 5x X Skip"]
    GiftCheck -->|"Friend Profile"| FriendGuard["5-Heart HSV Lucky Egg Guard<br/>-> Tap CADEAU or BACK"]

    GiftCheck -->|"No"| RocketCheck{"Rocket Enabled?<br/>HSV Reward / Party / Dialogue / Sticky Battle"}
    RocketCheck -->|"Dialogue"| RocketOCR["ML Kit OCR Taunt (EN/FR)<br/>-> activeRocketType + Green COMBAT Check"]
    RocketCheck -->|"Party"| RocketParty["OCR Saved Party Titles (up to 6 swipes)<br/>Match Counter Type -> UTILISER CETTE ÉQUIPE"]
    RocketCheck -->|"Sticky Battle (120ms)"| RocketCombat["1. Pink Hex Shield (y=0.845h)<br/>2. 3-Slot Charged Move + White Label -> Sweep<br/>3. 4x Fast Attack Burst"]
    RocketCheck -->|"Reward"| RocketRescue["Set inShadowEncounter=true<br/>Tap SAUVER LE POKÉMON"]

    RocketCheck -->|"No"| Classifier["LiteRT MobileNetV2 Classifier<br/>model_classifier_screen_v6.tflite (256x256)"]

    Classifier -->|"mapScreen"| MapTask["Priority Loop (model_detector_map_v2)<br/>Skip Pink Stops, long Cooldowns & Avatar"]
    Classifier -->|"pokestopScreen"| SpinTask["Skip Pink Disc -> Swipe Disc -> 900ms -> BACK"]
    Classifier -->|"encounterScreen"| EncTask["1. OCR Berry & Ball Drawers (No Master Ball)<br/>2. Clean 460ms Hold -> Capture -> Release<br/>3. Clamped X + Live Sliders Throw / Fast Catch"]
    Classifier -->|"rewardScreen"| RewardTask["Safe Bottom-Center Only (y>=0.88h)<br/>Blocks RECHARGER/ÉVOLUER -> OK/X (0.50w, 0.928h)"]
    Classifier -->|"menusScreen / xpProgressScreen"| SafeExit["Lucky Egg Bottom Guard (y > 0.75h) / BACK"]
```

### 1. Model Inventory (`app/app/src/main/assets/`)

| Model Asset | Runtime | Purpose & Notes |
| :--- | :--- | :--- |
| `model_classifier_screen_v6.tflite` | **LiteRT `Interpreter`** (fallback from MediaPipe) | Active 9-class screen classifier (`256×256`, MobileNetV2 `[-1, 1]`). Mapped via `labels_classifier.txt`. Reuses pre-allocated `pixelBuffer` and direct `ByteBuffer`. |
| `model_detector_map_v2.tflite` | MediaPipe `ObjectDetector` | Detects `pokemon`, `pokestop`, `rocket_pokestop`, `unable_pokestop`, `gym` on `mapScreen`. |
| `model_detector_encounter.tflite` | MediaPipe `ObjectDetector` | Detects `pokeball`, `boundingBox`, and `dynamicBox` during encounters. |
| `model_detector_clickable_v2.tflite` | MediaPipe `ObjectDetector` | Detects `clickable` buttons and `passenger` warning dialogs (`rewardScreen` adds deterministic fallback for Twilight tint). |
| `predictor.tflite` | LiteRT `Interpreter` | Legacy throw regressor (superseded by live hot-reloaded `throw_height_pct` & `throw_duration_ms` sliders). |
| `model_detector_friendship.tflite` | MediaPipe `ObjectDetector` *(optional)* | Skipped safely via `assetExists()` when absent; `FriendshipAnalyzer` (HSV) + `RocketOcrHelper` handle all gift flows deterministically. |

### 2. Concurrency & Gesture Design (`ActionLooper.java`)
- **Zero shared `Object lock`**: Every screenshot and gesture uses a dedicated local `CountDownLatch` (`captureScreenBlocking`, `dispatchGestureBlocking`, `tapBlocking`, `rawTapBlocking`, `rapidTapBurstBlocking`) and `performBackAndWait()` (`550 ms` sleep instead of 5 s `lock.wait()`).
- **Zero `ACTION_CANCEL` before throws**: In `taskEncounterScreen()`, `startHoldGesture(..., 460L)` captures the catch ring at `t = 360 ms`, then awaits `holdLatch` so the finger lifts cleanly before any throw is dispatched.
- **Fast Catch (`continueStroke`)**:
  - Disabled automatically whenever `inShadowEncounter == true` (protects Shadow Pokémon).
  - Phase 1 (`150 ms`, `willContinue = true`): drags right-side Pokéball drawer icon (`0.880w -> 0.775w` at `0.909h`, clear of Android 17 left-edge back gesture and center Pokéball hitbox).
  - Phase 2 (`continueStroke` + Throw): holds finger 1 stationary at `0.775w` while finger 2 throws from `pokeballCoords` to `(clampedFinalX, finalY)` using live slider settings (`54% / 180 ms`), holding `550 ms` past release.
  - Exit: waits `380 ms` -> taps center `(0.50w, 0.50h)` to close drawer -> waits `650 ms` -> taps calibrated Flee icon `(0.103w, 0.067h)`.

### 3. Live-Calibrated Visual Rules (Pixel 10 Pro XL `1080×2404`, Twilight-Safe)
- **PokéStop Cooldown**: `SpotCooldown { float x, y; long expiresAtMs; }` (`20 s`, `110 px` radius) + HSV pink-vs-blue filter on both map markers and open stop discs.
- **Gifts**:
  - Friends list received gift icon: magenta bow cluster in `[0.25w..0.50w, 0.31h..0.86h]`; capped at `6` empty scrolls.
  - Friend profile: 5 orange heart slots in `[0.405w..0.735w, 0.556h..0.592h]`; `nextHeartFillRatio >= 0.80` triggers Lucky Egg guard -> `BACK`.
  - Postcard screen (`isGiftSendOrOpenScreen`): top magenta bow + green action pill; ML Kit OCR reads `[0.14w..0.86w, 0.73h..0.892h]` to distinguish `OUVRIR/OPEN` vs `ENVOYER/SEND/STICKER`, enforces separate toggles & daily caps, optionally taps Pin `(0.90w, 0.857h)`, taps pill, and spams `X` `(0.50w, 0.941h)` `5×` @ `110 ms` (Silph Road animation skip).
- **Team GO Rocket**:
  - Dialogue screen: chest red `R` in `[0.30w..0.78w, 0.35h..0.53h]` (covers both male & female Grunts) AND either dark bottom banner or green `COMBAT` pill (`hasDialogueCombatButton`, `[0.24w..0.76w, 0.695h..0.752h]`).
  - Battle loop (`120 ms` cycle, classifier checked every 4th tick ONLY for `mapScreen > 0.90`):
    - **Protect Shield**: pink hexagon `[0.38w..0.62w, 0.785h..0.900h]` (`>= 36%` pink/magenta) + dark side panels (`>= 60%`) -> taps `(0.50w, 0.845h)`.
    - **Charged Moves (1 or 2 slots)**: checks `0.30w`, `0.70w`, `0.50w` at `y=0.892h`; requires inner disc bright (`V >= 0.58` >= 65% overall & >= 55% top half) **AND** bright white move-name text underneath `[cx±0.08w, 0.938h..0.960h]` (`>= 40` pixels) — prevents Pokémon bodies (e.g. Mewtwo's leg) from triggering false sweeps.
    - **Fast Attacks**: 4-tap bursts at `210 ms` in safe upper-center arena `(0.50w, 0.445h)`.
  - Reward screen (`isRocketRewardScreen`): sets `inShadowEncounter = true` and taps `SAUVER LE POKÉMON` `(0.50w, 0.704h)`.

---

## 5. System, Build, Tests & Roadmap

### Android Compatibility & Dependencies
- **SDK range**: `minSdk 30` (Android 11), `compileSdk 37` / `targetSdk 37` (Android 17).
- **16 KB page-size alignment**: Uses `com.google.mediapipe:tasks-vision:1.4.0`, `com.google.ai.edge.litert:litert:1.4.2`, and unbundled `com.google.android.gms:play-services-mlkit-text-recognition:19.0.1` (zero extra native `.so` files).
- **ABIs**: `armeabi-v7a`, `arm64-v8a`, `x86`.
- **Build & Unit Tests**:
  ```bash
  cd RegiBot/app
  ./gradlew assembleDebug testDebugUnitTest --no-daemon
  ```

### Dataset Snapshot (`ml-training/dataset/`, gitignored)
- `friendsScreen`: 258 | `mapScreen`: 84 | `rewardScreen`: 45 | `friendProfileScreen`: 44 | `menusScreen`: 34 | `pokestopScreen`: 22 | `encounterScreen`: 17 | `xpProgressScreen`: 11 | `eggScreen`: 0
- `rocketDialogueScreen`: 4 | `rocketPartyScreen`: 1 | `rocketBattleScreen`: 5 (incl. `rocket_shield_01.png` & `rocket_battle_hud2.png`) | `rocketRewardScreen`: 1

### Planned Next Steps (Handover Roadmap)
1. **Dynamic Rocket Counter Picker (without saved parties)**: On `rocketPartyScreen`, when `selectMatchingSavedParty()` finds no pre-saved party matching the Grunt's counter types, tap party slots `0 / 1 / 2`, detect the Pokémon storage search `EditText` via `AccessibilityNodeInfo.ACTION_SET_TEXT` (using FR/EN `searchQuery` inferred from OCR language), and tap the top 3 highest-CP counter Pokémon.
2. **Rocket PokéStop Map Detection**: `model_detector_map_v2.tflite` currently scores Rocket Leader stops low (`~0.067`). Add either a dark/red-`R` HSV map fallback or retrain/fine-tune the map detector with live Rocket PokéStop & Balloon captures.
3. **Live Verification of New Features**:
   - Test **Ball & Berry OCR selection** live with `Super Ball` / `Hyper Ball` and `Baie Framby` / `Baie Nanana` / `Baie Nanab` on both wild and Shadow encounters.
   - Verify **Fast Catch Flee timing** (`+380 ms` close drawer, `+650 ms` Flee) exits cleanly during ball shake without waiting for the reward animation.
   - Test **Gift Send** flow end-to-end (including the gift inventory selection screen when tapping `CADEAU` to send a new gift).
4. **Retrain Screen Classifier (`v7`)**: Incorporate the newly captured `rocket*` datasets (plus `eggScreen` frames) into `model_classifier_screen_v7.tflite` and rebalance class counts.
