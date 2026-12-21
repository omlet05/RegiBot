package com.juancavr6.regibot.executor;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.Log;
import android.view.Display;

import androidx.annotation.NonNull;

import com.juancavr6.regibot.controller.EncounterPolicy;
import com.juancavr6.regibot.controller.GiftPolicy;
import com.juancavr6.regibot.controller.SettingsController;
import com.juancavr6.regibot.controller.TeamRocketPolicy;
import com.juancavr6.regibot.ml.FriendshipAnalyzer;
import com.juancavr6.regibot.ml.ModelHandler;
import com.juancavr6.regibot.ml.RocketAnalyzer;
import com.juancavr6.regibot.ml.RocketOcrHelper;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.services.FloatingMenuService;
import com.juancavr6.regibot.utils.CrashLogger;
import com.juancavr6.regibot.utils.CustomUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class ActionLooper implements Runnable {

    private static final String TAG = "ActionLooper";

    // AccessibilityService reference
    private final ActionService service;

    // Running flags (volatile for safe visibility between UI thread and worker thread)
    private volatile boolean isRunning;
    private volatile boolean isPaused;

    // Models instances
    private ModelHandler.Detector
            model_map,
            model_encounter,
            model_clickable;
    private ModelHandler.Classifier model_classifier;
    private ModelHandler.Predictor model_predictor;
    // Détecteur optionnel pour la feature cadeaux (cœurs d'amitié, boutons cadeau).
    // Si l'asset model_detector_friendship.tflite est absent, FriendshipAnalyzer (HSV) prend le relais.
    private ModelHandler.Detector model_friendship;

    // Settings Controller instance
    private final SettingsController controller;

    // Last screenshot made
    public volatile Bitmap lastScreenShot;
    private long lastScreenshotRequestMs = 0L;
    private static final long MIN_SCREENSHOT_INTERVAL_MS = 380L; // Android 17 takeScreenshot rate-limit

    // Anti-boucle : mémorise les coordonnées des PokéStops déjà ouverts récemment (vrai long ms, jamais float !)
    private static final long POKESTOP_COOLDOWN_MS = 300_000L; // 5 minutes (demande utilisateur)
    private static final float POKESTOP_COOLDOWN_RADIUS_PX = 110f;
    private static final int MAX_EMPTY_FRIEND_SCROLLS = 6;

    private static final class SpotCooldown {
        final float x;
        final float y;
        final long expiresAtMs;

        SpotCooldown(float x, float y, long expiresAtMs) {
            this.x = x;
            this.y = y;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private final List<SpotCooldown> recentPokestops = new ArrayList<>();
    private float lastMapTapX = -1f;
    private float lastMapTapY = -1f;
    private long lastMapTapMs = 0L;
    private boolean waitingStopOpen = false; // true après un tap de stop, tant que le disque ne s'est pas ouvert
    private Bitmap prevMapShot = null;
    private int staticMapCycles = 0;

    /** true si deux captures sont quasi identiques (< 8 % de pixels différents) = écran figé. */
    private boolean isScreenStatic(Bitmap a, Bitmap b) {
        if (a == null || b == null || a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return false;
        int w = a.getWidth(), h = a.getHeight();
        int diff = 0, total = 0;
        for (int y = 0; y < h; y += 60) {
            for (int x = 0; x < w; x += 60) {
                total++;
                if (a.getPixel(x, y) != b.getPixel(x, y)) diff++;
            }
        }
        return total > 0 && (diff / (float) total) < 0.08f;
    }
    private int profileMissCount = 0;
    private int friendsScrollMissCount = 0;
    // Anti-boucle cadeaux : si le MÊME cadeau (même position) est détecté plusieurs fois
    // de suite, l'envoi précédent a échoué -> on le met en skip et on scrolle.
    private RectF lastGiftBox = null;
    private int sameGiftCount = 0;
    private final java.util.List<RectF> skippedGifts = new java.util.ArrayList<>();

    private boolean isSkippedGift(RectF box) {
        for (RectF s : skippedGifts) {
            if (Math.abs(box.centerX() - s.centerX()) < 40 && Math.abs(box.centerY() - s.centerY()) < 40) {
                return true;
            }
        }
        return false;
    }

    private void scrollFriendsList() throws InterruptedException {
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();
        Path scrollPath = new Path();
        scrollPath.moveTo(w * 0.50f, h * 0.78f);
        scrollPath.lineTo(w * 0.50f, h * 0.30f);
        GestureDescription.Builder gb = new GestureDescription.Builder();
        gb.addStroke(new GestureDescription.StrokeDescription(scrollPath, 0, 350L));
        dispatchGestureBlocking(gb.build(), "scrollFriendsSkip");
        Thread.sleep(500L);
    }
    private String lastClass = null; // classe du cycle précédent (anti-confusion)

    // État rencontre Pokémon (réinitialisé à chaque nouvelle rencontre)
    private boolean ballSelectedForEncounter = false;
    private boolean berryAppliedForThrow = false;

    // État Team GO Rocket (protège la capture du Pokémon obscur contre le Fast Catch)
    private TeamRocketPolicy.RocketOpponentType activeRocketType = TeamRocketPolicy.RocketOpponentType.UNKNOWN;
    private int rocketShieldsRemaining = 2;
    private boolean inShadowEncounter = false;
    private boolean rocketGameIsFrench = false;
    private int rocketBattleTick = 0;

    public ActionLooper(ActionService service) {
        this.service = service;
        this.controller = SettingsController.getInstance(service);
    }

    @Override
    public void run() {
        try {
            if (model_map == null) loadModels();
            controller.reloadAllValues();

            if (FloatingMenuService.instance != null) {
                service.mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (FloatingMenuService.instance != null) {
                            FloatingMenuService.instance.onModelsLoaded();
                        }
                    }
                });
            }

            isRunning = true;
            isPaused = true;
            lastClass = null;
            while (isRunning) {
                if (isPaused) {
                    try {
                        Thread.sleep(250);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    continue;
                }

                // Boucle résiliente (issue #1 "Stops randomly") : une erreur ne doit jamais
                // tuer le thread, sinon le bot s'arrête définitivement jusqu'au redémarrage.
                try {
                    // Recharger les réglages à chaque cycle pour appliquer les changements à chaud
                    controller.reloadAllValues();

                    // Cadence accélérée pendant un combat Team GO Rocket pour maximiser le DPS
                    long sleepMs = "rocketBattleScreen".equals(lastClass)
                            ? 120L
                            : Math.max(150L, controller.getCycleInterval());
                    Thread.sleep(sleepMs);

                    if (!captureScreenBlocking() || lastScreenShot == null || model_classifier == null) {
                        Log.w(TAG, "run(): skipped cycle (lastScreenShot=" + (lastScreenShot != null)
                                + ", model_classifier=" + (model_classifier != null) + ")");
                        continue;
                    }

                    // --- 1. Flux Cadeaux (détecteurs HSV + OCR déterministes) ---
                    if (controller.shouldGiftsEnabled()) {
                        if (FriendshipAnalyzer.isGiftSendOrOpenScreen(lastScreenShot)) {
                            handleGiftPostcardScreen();
                            continue;
                        }
                        // Bypass classifieur uniquement dans le flux amis et si au moins 1 cœur plein est visible
                        if (lastClass != null && lastClass.startsWith("friend")
                                && FriendshipAnalyzer.analyzeProfileHearts(lastScreenShot).filledHearts >= 1) {
                            Log.i(TAG, "Profil ami détecté via HSV (bypass classifieur)");
                            taskFriendProfile();
                            lastClass = "friendProfileScreen";
                            continue;
                        }
                    }

                    // --- 2. Flux Team GO Rocket (HSV + OCR déterministes) ---
                    if (controller.shouldRocketBattleEnabled()) {
                        if (RocketAnalyzer.isRocketRewardScreen(lastScreenShot)) {
                            Log.i(TAG, "Écran récompenses Team GO Rocket détecté via HSV : tap SAUVER LE POKÉMON");
                            rocketBattleTick = 0;
                            taskRocketRewardScreen();
                            lastClass = "rocketRewardScreen";
                            continue;
                        }
                        if (RocketAnalyzer.isRocketPartyScreen(lastScreenShot)) {
                            Log.i(TAG, "Écran équipe Team GO Rocket détecté via HSV");
                            rocketBattleTick = 0;
                            taskRocketPartyScreen();
                            lastClass = "rocketPartyScreen";
                            continue;
                        }
                        if (!"encounterScreen".equals(lastClass)
                                && RocketAnalyzer.isRocketDialogueScreen(lastScreenShot)) {
                            Log.i(TAG, "Dialogue Team GO Rocket détecté via HSV (bypass classifieur)");
                            rocketBattleTick = 0;
                            taskRocketDialogueScreen();
                            lastClass = "rocketDialogueScreen";
                            continue;
                        }
                        // Boucle de combat sticky tant qu'on est en combat Rocket (sort sur rewardScreen ou mapScreen > 0.85)
                        if ("rocketPartyScreen".equals(lastClass) || "rocketBattleScreen".equals(lastClass)) {
                            rocketBattleTick++;
                            // Ne lancer le classifieur complet qu'1 cycle sur 4 en plein combat pour rester réactif.
                            // Ne sortir que sur retour carte (>0.90) ; le dialogue de défaite et l'écran
                            // SAUVER LE POKÉMON sont déjà interceptés juste au-dessus par HSV.
                            if (rocketBattleTick % 4 == 0) {
                                model_classifier.classify(lastScreenShot);
                                String checkCls = model_classifier.getClassName(0);
                                float checkScore = model_classifier.getScore(0);
                                if ("mapScreen".equals(checkCls) && checkScore > 0.90f) {
                                    Log.i(TAG, "Fin du combat Rocket (retour carte, score=" + checkScore + ")");
                                    rocketBattleTick = 0;
                                    lastClass = "mapScreen";
                                    continue;
                                }
                            }
                            taskRocketBattleScreen();
                            lastClass = "rocketBattleScreen";
                            continue;
                        }
                    }

                    // --- 3. Classification générale de l'écran ---
                    model_classifier.classify(lastScreenShot);
                    String cls = model_classifier.getClassName(0);
                    float score = model_classifier.getScore(0);
                    Log.i(TAG, "run(): Class  " + cls + " " + score);

                    if (controller.isValidClassification(model_classifier)) {
                        if (!"encounterScreen".equals(cls)) {
                            ballSelectedForEncounter = false;
                            berryAppliedForThrow = false;
                        }
                        boolean updateLastClass = true;
                        switch (cls) {
                            case "mapScreen":
                                friendsScrollMissCount = 0;
                                taskMapScreen();
                                break;
                            case "pokestopScreen":
                                taskPokestopScreen();
                                break;
                            case "encounterScreen":
                                taskEncounterScreen();
                                break;
                            case "rewardScreen":
                                taskRewardScreen();
                                break;
                            case "eggScreen":
                                taskEggScreen();
                                break;
                            case "menusScreen":
                                // Anti-confusion : ne pas quitter une rencontre ni un combat Rocket sur faux positif
                                if (("encounterScreen".equals(lastClass) || (lastClass != null && lastClass.startsWith("rocket")))
                                        && score < 0.9f) {
                                    Log.d(TAG, "menusScreen ignoré (confiance " + score + " pendant " + lastClass + ")");
                                    updateLastClass = false;
                                } else {
                                    taskMenusScreen();
                                }
                                break;
                            case "xpProgressScreen":
                                taskXpProgressScreen();
                                break;
                            case "friendsScreen":
                                taskFriendsScreen();
                                break;
                            case "friendProfileScreen":
                                taskFriendProfile();
                                break;
                            case "rocketDialogueScreen":
                                taskRocketDialogueScreen();
                                break;
                            case "rocketPartyScreen":
                                taskRocketPartyScreen();
                                break;
                            case "rocketBattleScreen":
                                taskRocketBattleScreen();
                                break;
                            case "rocketRewardScreen":
                                taskRocketRewardScreen();
                                break;
                            default:
                                performBackAndWait();
                                break;
                        }
                        if (updateLastClass) {
                            lastClass = cls;
                        }
                    } else {
                        Log.i(TAG, "run(): Classification rejected by threshold: " + cls + " " + score);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    if (!isRunning) break;
                } catch (Throwable t) {
                    // Ne jamais tuer la boucle : log et on continue au cycle suivant
                    CrashLogger.logCrash(t);
                    Log.e(TAG, "Cycle error (ignored, loop continues)", t);
                }
            }
        } catch (Throwable t) {
            CrashLogger.logCrash(t);
            Log.e(TAG, "ActionLooper CRASHED", t);
        }
    }

    public void loadModels() {
        CrashLogger.log("Called loadModels");
        model_map = ModelHandler.buildDetector(service, "model_detector_map_v2.tflite", controller.getMaxResults());
        CrashLogger.log("Loaded model_map");
        model_encounter = ModelHandler.buildDetector(service, "model_detector_encounter.tflite", controller.getMaxResults());
        CrashLogger.log("Loaded model_encounter");
        model_clickable = ModelHandler.buildDetector(service, "model_detector_clickable_v2.tflite", controller.getMaxResults());
        CrashLogger.log("Loaded model_clickable");
        model_classifier = ModelHandler.buildClassifier(service, "model_classifier_screen_v6.tflite", controller.getMaxResults());
        CrashLogger.log("Loaded model_classifier: " + (model_classifier != null));
        Log.i(TAG, "loadModels(): model_classifier=" + (model_classifier != null)
                + " model_map=" + (model_map != null)
                + " model_encounter=" + (model_encounter != null)
                + " model_clickable=" + (model_clickable != null));
        model_predictor = ModelHandler.buildPredictor(service, "predictor.tflite");
        CrashLogger.log("Loaded model_predictor");
        // Optionnel : absent tant que le modèle n'est pas fourni/entraîné
        model_friendship = ModelHandler.buildDetector(service, "model_detector_friendship.tflite", controller.getMaxResults());
        CrashLogger.log("Loaded model_friendship: " + (model_friendship != null));
    }

    public void pause() { this.isPaused = true; }
    public void resume() { this.isPaused = false; }
    public void stop() { this.isRunning = false; }

    // =========================================================================
    //  Primitives bloquantes sûres (CountDownLatch — zéro deadlock 5s)
    // =========================================================================

    private int getFullDisplayWidth() {
        Bitmap bmp = lastScreenShot;
        return (bmp != null) ? bmp.getWidth() : service.displayWidth;
    }

    private int getFullDisplayHeight() {
        Bitmap bmp = lastScreenShot;
        return (bmp != null) ? bmp.getHeight() : service.displayHeight;
    }

    private boolean captureScreenBlocking() throws InterruptedException {
        long elapsed = System.currentTimeMillis() - lastScreenshotRequestMs;
        if (elapsed < MIN_SCREENSHOT_INTERVAL_MS) {
            Thread.sleep(MIN_SCREENSHOT_INTERVAL_MS - elapsed);
        }
        lastScreenshotRequestMs = System.currentTimeMillis();

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean success = new AtomicBoolean(false);

        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor,
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(@NonNull AccessibilityService.ScreenshotResult screenshotResult) {
                        try {
                            Bitmap hw = Bitmap.wrapHardwareBuffer(
                                    screenshotResult.getHardwareBuffer(),
                                    screenshotResult.getColorSpace());
                            if (hw != null) {
                                lastScreenShot = hw.copy(Bitmap.Config.ARGB_8888, true);
                                success.set(lastScreenShot != null);
                            }
                        } catch (RuntimeException e) {
                            Log.e(TAG, "Capture conversion Failed", e);
                        } finally {
                            try {
                                screenshotResult.getHardwareBuffer().close();
                            } catch (RuntimeException ignored) {}
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        Log.e(TAG, "Capture Failed (code=" + errorCode + ")");
                        latch.countDown();
                    }
                });

        boolean signaled = latch.await(controller.getWaitTimeout(), TimeUnit.MILLISECONDS);
        if (!signaled) {
            Log.w(TAG, "captureScreenBlocking() timed out");
        }
        return signaled && success.get();
    }

    private boolean dispatchGestureBlocking(GestureDescription gesture, String label) throws InterruptedException {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean completed = new AtomicBoolean(false);

        boolean dispatched = service.dispatchGesture(gesture, new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                completed.set(true);
                latch.countDown();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.w(TAG, "Gesture cancelled: " + label);
                latch.countDown();
            }
        }, null);

        if (!dispatched) {
            Log.w(TAG, "dispatchGesture returned false: " + label);
            return false;
        }

        boolean signaled = latch.await(controller.getWaitTimeout(), TimeUnit.MILLISECONDS);
        if (!signaled) {
            Log.w(TAG, "Gesture timed out: " + label);
        }
        return signaled && completed.get();
    }

    private boolean rawTapBlocking(RectF box) throws InterruptedException {
        if (box == null) return false;
        int x = Math.round(box.centerX());
        int y = Math.round(box.centerY());
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x, y);
        Log.i(TAG, "Raw Tapping --> " + x + " , " + y);
        GestureDescription.Builder gb = new GestureDescription.Builder();
        gb.addStroke(new GestureDescription.StrokeDescription(p, 0, 20L));
        return dispatchGestureBlocking(gb.build(), "rawTap(" + x + "," + y + ")");
    }

    private boolean tapBlocking(RectF box) throws InterruptedException {
        if (box == null) return false;
        int x = Math.round(box.centerX());
        int y = Math.round(box.centerY());
        if (!CustomUtils.isValidSectionForTap(x, y, getFullDisplayWidth(), getFullDisplayHeight())) {
            Log.w(TAG, "Tap rejected by isValidSectionForTap: " + x + "," + y);
            return false;
        }
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x, y);
        Log.v(TAG, "Tapping --> " + x + " , " + y);
        GestureDescription.Builder gb = new GestureDescription.Builder();
        gb.addStroke(new GestureDescription.StrokeDescription(p, 0, 15L));
        return dispatchGestureBlocking(gb.build(), "tap(" + x + "," + y + ")");
    }

    private boolean rapidTapBurstBlocking(RectF box, int count, long intervalMs, long initialDelayMs) throws InterruptedException {
        if (box == null || count <= 0) return false;
        int x = Math.round(box.centerX());
        int y = Math.round(box.centerY());
        Path tapPath = new Path();
        tapPath.moveTo(x, y);
        tapPath.lineTo(x, y);
        GestureDescription.Builder gb = new GestureDescription.Builder();
        for (int i = 0; i < count; i++) {
            long start = initialDelayMs + (i * intervalMs);
            gb.addStroke(new GestureDescription.StrokeDescription(tapPath, start, 20L));
        }
        Log.i(TAG, "Rapid tap burst x" + count + " --> " + x + " , " + y);
        return dispatchGestureBlocking(gb.build(), "burst(" + x + "," + y + ")");
    }

    private void performBackAndWait() throws InterruptedException {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        Thread.sleep(550L);
    }

    // =========================================================================
    //  Carte & PokéStops
    // =========================================================================

    /**
     * Vérifie si un PokéStop détecté sur la carte est déjà tourné (rose/violet, en cooldown)
     * plutôt que bleu/cyan (tournable).
     */
    private boolean isPokestopPinkCooldown(Bitmap bitmap, RectF box) {
        if (bitmap == null || box == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int x0 = Math.max(0, Math.round(box.left));
        int x1 = Math.min(w - 1, Math.round(box.right));
        int y0 = Math.max(0, Math.round(box.top));
        int y1 = Math.min(h - 1, Math.round(box.bottom));
        float[] hsv = new float[3];
        int blueHits = 0;
        int pinkHits = 0;
        for (int y = y0; y <= y1; y += 6) {
            for (int x = x0; x <= x1; x += 6) {
                android.graphics.Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[1] < 0.30f || hsv[2] < 0.35f) continue;
                float hue = hsv[0];
                if (hue >= 180f && hue <= 225f) {
                    blueHits++;
                } else if (hue >= 270f && hue <= 345f) {
                    pinkHits++;
                }
            }
        }
        return pinkHits > blueHits && pinkHits >= 12;
    }

    private boolean isNearRecentPokestop(float x, float y) {
        long now = System.currentTimeMillis();
        recentPokestops.removeIf(entry -> now >= entry.expiresAtMs);
        float radiusSq = POKESTOP_COOLDOWN_RADIUS_PX * POKESTOP_COOLDOWN_RADIUS_PX;
        for (SpotCooldown entry : recentPokestops) {
            float dx = x - entry.x;
            float dy = y - entry.y;
            if ((dx * dx + dy * dy) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private void recordRecentPokestop(float x, float y) {
        if (x < 0f || y < 0f) return;
        long now = System.currentTimeMillis();
        recentPokestops.removeIf(entry -> now >= entry.expiresAtMs);
        recentPokestops.add(new SpotCooldown(x, y, now + POKESTOP_COOLDOWN_MS));
    }

    /** Vérifie si le disque du PokéStop ouvert est déjà rose/violet (en cooldown). */
    private boolean isOpenPokestopDiscPink(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];
        int blueHits = 0;
        int pinkHits = 0;
        for (int y = Math.round(h * 0.25f); y < Math.round(h * 0.65f); y += 12) {
            for (int x = Math.round(w * 0.15f); x < Math.round(w * 0.85f); x += 12) {
                android.graphics.Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[1] < 0.35f || hsv[2] < 0.40f) continue;
                float hue = hsv[0];
                if (hue >= 180f && hue <= 225f) blueHits++;
                else if (hue >= 275f && hue <= 345f) pinkHits++;
            }
        }
        return pinkHits > blueHits && pinkHits >= 60;
    }

    private void taskMapScreen() throws InterruptedException {
        inShadowEncounter = false;
        activeRocketType = TeamRocketPolicy.RocketOpponentType.UNKNOWN;
        rocketShieldsRemaining = 2;
        rocketBattleTick = 0;

        // Si on vient de taper un stop et qu'on est TOUJOURS sur la carte, le disque ne s'est
        // pas ouvert (stop déjà tourné / grisé / hors de portée) -> cooldown long, pas de re-tap.
        if (waitingStopOpen && lastMapTapMs > 0 && System.currentTimeMillis() - lastMapTapMs < 8000L) {
            recordRecentPokestop(lastMapTapX, lastMapTapY);
            Log.i(TAG, "Stop non ouvert après tap -> cooldown 5 min (" + Math.round(lastMapTapX) + "," + Math.round(lastMapTapY) + ")");
            waitingStopOpen = false;
            lastMapTapMs = 0L;
            return;
        }
        waitingStopOpen = false;

        // Écran figé : si la carte ne bouge pas pendant plusieurs cycles, on ne spamme pas les taps
        if (prevMapShot != null && isScreenStatic(prevMapShot, lastScreenShot)) {
            staticMapCycles++;
        } else {
            staticMapCycles = 0;
        }
        prevMapShot = lastScreenShot != null ? lastScreenShot.copy(Bitmap.Config.ARGB_8888, false) : null;
        if (staticMapCycles >= 4) {
            Log.i(TAG, "Écran figé depuis " + staticMapCycles + " cycles : pas de tap PokéStop");
            return;
        }

        model_map.detect(lastScreenShot);
        Log.d(TAG, "run(): Scanning the map : " + model_map.getDetectionList().toString());
        float threshold = controller.getDetectorThreshold();
        int count = model_map.getDetectionList().size();
        int fullW = getFullDisplayWidth();
        int fullH = getFullDisplayHeight();

        // Respecte strictement l'ordre et l'activation définis par l'utilisateur dans la liste de priorités
        List<String> priorityList = controller.getPriorityObjectList();
        for (String wantedClass : priorityList) {
            for (int i = 0; i < count; i++) {
                if (model_map.getScore(i) < threshold) break;
                String matchedClass = CustomUtils.trimAll(model_map.getClassName(i));
                if (!wantedClass.equals(matchedClass)) continue;

                RectF box = model_map.getBoundingBox(i);
                float cx = box.centerX();
                float cy = box.centerY();

                if (isNearRecentPokestop(cx, cy)) {
                    Log.d(TAG, "Zone PokéStop en cooldown (" + Math.round(cx) + "," + Math.round(cy) + ") ignorée");
                    continue;
                }
                // Ignorer l'avatar du joueur au centre de la carte
                if (cx > fullW * 0.43f && cx < fullW * 0.57f && cy > fullH * 0.58f && cy < fullH * 0.68f) {
                    Log.d(TAG, "Avatar joueur ignoré (" + Math.round(cx) + "," + Math.round(cy) + ")");
                    continue;
                }
                // NOTE : le blocage HSV "rose = cooldown" a été retiré. Dans Pokémon GO le rose
                // correspond à un leurre (tournable) et le vrai cooldown est un stop GRISÉ.
                // Sous Twilight, les stops bleus virent au violet (hue médian ~300 mesuré sur
                // capture réelle) -> faux positifs qui mettaient TOUS les stops en cooldown.
                // Le cooldown temporel (20 s, recentPokestops) suffit à éviter les doubles tours.

                Log.i(TAG, "Map -> tap " + matchedClass + " score=" + model_map.getScore(i)
                        + " at (" + Math.round(cx) + "," + Math.round(cy) + ")");
                if (tapBlocking(box)) {
                    lastMapTapX = cx;
                    lastMapTapY = cy;
                    lastMapTapMs = System.currentTimeMillis();
                    waitingStopOpen = true;
                    staticMapCycles = 0;
                    return;
                }
            }
        }
    }

    private void taskPokestopScreen() throws InterruptedException {
        waitingStopOpen = false; // le disque s'est bien ouvert
        staticMapCycles = 0;
        if (System.currentTimeMillis() - lastMapTapMs < 4000L) {
            recordRecentPokestop(lastMapTapX, lastMapTapY);
        }
        // Le test HSV "disque rose = cooldown" est désactivé (faux positifs Twilight + rose=leurre).
        // Si le disque est réellement en cooldown (grisé dans le jeu), le spin ne rapporte rien
        // et le cooldown temporel de 20 s empêche de réessayer immédiatement.
        performActionSpinDisc();
    }

    private void performActionSpinDisc() throws InterruptedException {
        int fullW = getFullDisplayWidth();
        int fullH = getFullDisplayHeight();
        float x = fullW * 0.50f;
        float y = fullH * 0.48f;

        Path swipePath = new Path();
        swipePath.moveTo(x - fullW * 0.12f, y);
        swipePath.lineTo(x + fullW * 0.28f, y);

        GestureDescription.Builder gb = new GestureDescription.Builder();
        gb.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 280L));

        if (dispatchGestureBlocking(gb.build(), "spinDisc")) {
            Thread.sleep(900L);
            performBackAndWait();
        }
    }

    // =========================================================================
    //  Rencontre Pokémon & Fast Catch
    // =========================================================================

    private void taskEncounterScreen() throws InterruptedException {
        final float[] pokeballCoords = resolvePokeballCoords();
        if (pokeballCoords[1] == 0.0f) return;

        // 0. Choix de Baie & Poké Ball configurés (OCR sur les tiroirs, jamais de Master Ball)
        if (controller.getBerryType() != EncounterPolicy.BerryType.NONE && !berryAppliedForThrow) {
            applyConfiguredBerry(controller.getBerryType());
            berryAppliedForThrow = true;
            if (!captureScreenBlocking() || lastScreenShot == null) return;
        }
        if (!inShadowEncounter
                && controller.getBallType() != EncounterPolicy.BallType.DEFAULT
                && !ballSelectedForEncounter) {
            selectConfiguredBall(controller.getBallType());
            ballSelectedForEncounter = true;
            if (!captureScreenBlocking() || lastScreenShot == null) return;
        }

        // 1. Maintien court de la Pokéball (460ms) pour afficher le cercle de capture,
        //    capture pendant le maintien puis relâchement PROPRE avant le lancer (zéro ACTION_CANCEL !)
        CountDownLatch holdLatch = startHoldGesture(pokeballCoords, 460L);
        Thread.sleep(360L);
        boolean captured = captureScreenBlocking();
        holdLatch.await(1200L, TimeUnit.MILLISECONDS);
        if (!captured || lastScreenShot == null) return;

        model_encounter.detect(lastScreenShot);
        Log.d(TAG, "run(): Finding BoundingBox " + model_encounter.getDetectionList());

        int boundingBoxIndex = controller.lookForMatchAtEncounter(model_encounter, "boundingBox");
        int dynamicBoxIndex = controller.lookForMatchAtEncounter(model_encounter, "dynamicBox");

        if (boundingBoxIndex > -1 && dynamicBoxIndex > -1) {
            // Laisser la Pokéball revenir complètement au repos avant le lancer
            Thread.sleep(120L);
            manageThrow(boundingBoxIndex, pokeballCoords);
            // En cas de sortie de balle (breakout), réappliquer la baie au lancer suivant
            berryAppliedForThrow = false;
        }
    }

    /**
     * Ouvre le tiroir à baies (0.120w, 0.909h), localise la baie demandée via OCR (scroll 1x si besoin),
     * sélectionne la baie puis tape au centre pour nourrir le Pokémon.
     */
    private void applyConfiguredBerry(EncounterPolicy.BerryType berryType) throws InterruptedException {
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();
        Log.i(TAG, "Application baie configurée : " + berryType);

        rawTapBlocking(new RectF(w * 0.08f, h * 0.88f, w * 0.16f, h * 0.94f));
        Thread.sleep(550L);

        RectF labelRect = null;
        for (int page = 0; page < 2; page++) {
            if (!captureScreenBlocking() || lastScreenShot == null) break;
            labelRect = RocketOcrHelper.findMatchingTextRect(
                    lastScreenShot, 0.02f, 0.72f, 0.98f, 0.97f,
                    text -> EncounterPolicy.matchesBerryLabel(text, berryType),
                    900L);
            if (labelRect != null) break;
            if (page == 0) {
                // Faire défiler le tiroir vers la gauche pour voir Framby dorée / Nanana argentée
                Path swipe = new Path();
                swipe.moveTo(w * 0.82f, h * 0.86f);
                swipe.lineTo(w * 0.18f, h * 0.86f);
                GestureDescription.Builder gb = new GestureDescription.Builder();
                gb.addStroke(new GestureDescription.StrokeDescription(swipe, 0, 260L));
                dispatchGestureBlocking(gb.build(), "scrollBerryDrawer");
                Thread.sleep(450L);
            }
        }

        if (labelRect != null) {
            float tapX = labelRect.centerX();
            float tapY = Math.max(h * 0.76f, labelRect.centerY() - h * 0.045f);
            Log.i(TAG, "Baie " + berryType + " trouvée -> sélection (" + Math.round(tapX) + "," + Math.round(tapY) + ")");
            rawTapBlocking(new RectF(tapX - 20f, tapY - 20f, tapX + 20f, tapY + 20f));
            Thread.sleep(550L);
            // Nourrir le Pokémon (tap centre écran)
            rawTapBlocking(new RectF(w * 0.45f, h * 0.48f, w * 0.55f, h * 0.56f));
            Thread.sleep(950L);
        } else {
            Log.i(TAG, "Baie " + berryType + " introuvable (stock vide ?) -> fermeture tiroir");
            rawTapBlocking(new RectF(w * 0.46f, h * 0.46f, w * 0.54f, h * 0.54f));
            Thread.sleep(400L);
        }
    }

    /**
     * Ouvre le tiroir Poké Ball (0.880w, 0.909h), localise la Ball demandée via OCR (jamais Master Ball)
     * et la sélectionne.
     */
    private void selectConfiguredBall(EncounterPolicy.BallType ballType) throws InterruptedException {
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();
        Log.i(TAG, "Sélection Poké Ball configurée : " + ballType);

        rawTapBlocking(new RectF(w * 0.84f, h * 0.88f, w * 0.92f, h * 0.94f));
        Thread.sleep(550L);

        if (!captureScreenBlocking() || lastScreenShot == null) return;
        RectF labelRect = RocketOcrHelper.findMatchingTextRect(
                lastScreenShot, 0.02f, 0.72f, 0.98f, 0.97f,
                text -> EncounterPolicy.matchesBallLabel(text, ballType),
                900L);

        if (labelRect != null) {
            float tapX = labelRect.centerX();
            float tapY = Math.max(h * 0.76f, labelRect.centerY() - h * 0.045f);
            Log.i(TAG, "Ball " + ballType + " trouvée -> sélection (" + Math.round(tapX) + "," + Math.round(tapY) + ")");
            rawTapBlocking(new RectF(tapX - 20f, tapY - 20f, tapX + 20f, tapY + 20f));
            Thread.sleep(600L);
        } else {
            Log.i(TAG, "Ball " + ballType + " introuvable (stock vide ?) -> fermeture tiroir");
            rawTapBlocking(new RectF(w * 0.46f, h * 0.46f, w * 0.54f, h * 0.54f));
            Thread.sleep(400L);
        }
    }

    private CountDownLatch startHoldGesture(float[] coords, long durationMs) {
        final CountDownLatch latch = new CountDownLatch(1);
        int x = Math.round(coords[0]);
        int y = Math.round(coords[1]);
        Path holdPath = new Path();
        holdPath.moveTo(x, y);
        holdPath.lineTo(x, y);

        GestureDescription.Builder gb = new GestureDescription.Builder();
        gb.addStroke(new GestureDescription.StrokeDescription(holdPath, 0, durationMs));

        boolean dispatched = service.dispatchGesture(gb.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                latch.countDown();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.w(TAG, "Gesture Hold Cancelled");
                latch.countDown();
            }
        }, null);

        if (!dispatched) {
            latch.countDown();
        }
        return latch;
    }

    private float[] resolvePokeballCoords() {
        final float[] coords = new float[2];
        int fullW = getFullDisplayWidth();
        int fullH = getFullDisplayHeight();

        if (controller.shouldFixedPokeball()) {
            Log.d(TAG, "run(): Using fixed Pokeball coords");
            return getFixedCoords();
        }
        if (!controller.shouldSaveCoords() || !controller.isPokeballCoordsSet()) {
            model_encounter.detect(lastScreenShot);
            Log.d(TAG, "run(): Finding Pokeball: " + model_encounter.getDetectionList());

            int pokeballIndex = controller.lookForMatchAtEncounter(model_encounter, "pokeball");
            if (pokeballIndex > -1) {
                float centerX = model_encounter.getBoundingBox(pokeballIndex).centerX();
                float centerY = model_encounter.getBoundingBox(pokeballIndex).centerY();

                if (CustomUtils.isValidSectionForPokeball(centerX, centerY, fullW, fullH)) {
                    coords[0] = centerX;
                    coords[1] = centerY;
                    if (controller.shouldSaveCoords()) {
                        controller.setPokeballCoords(coords);
                    }
                    Log.d(TAG, "run(): Using detected Pokeball coords");
                    return coords;
                }
            }
            Log.d(TAG, "run(): Using (fallback) fixed Pokeball coords");
            return getFixedCoords();
        }
        Log.d(TAG, "run(): Using saved Pokeball coords");
        return controller.getPokeballCoords();
    }

    private float[] getFixedCoords() {
        return new float[]{
                getFullDisplayWidth() / 2f,
                getFullDisplayHeight() * 0.91f
        };
    }

    private void manageThrow(int boundingBoxIndex, float[] pokeballCoords) throws InterruptedException {
        int fullW = getFullDisplayWidth();
        int fullH = getFullDisplayHeight();
        RectF boundingBox = model_encounter.getBoundingBox(boundingBoxIndex);

        // Empêche les lancers en diagonale extrême sur faux positifs du détecteur
        float finalX = Math.max(fullW * 0.34f, Math.min(fullW * 0.66f, boundingBox.centerX()));
        // Réglable à chaud dans Parameters (pas besoin de rebuild)
        float pct = controller.getThrowHeightPct() / 100f;
        float finalY = Math.max(80f, pokeballCoords[1] - (fullH * pct));
        long throwDuration = Math.max(100L, controller.getThrowDurationMs());

        if (controller.shouldFastCatch() && !inShadowEncounter) {
            performActionFastThrow(pokeballCoords, finalX, finalY, throwDuration);
        } else {
            performActionThrow(pokeballCoords, finalX, finalY, throwDuration);
        }
    }

    private void performActionThrow(float[] pokeballCoords, float finalX, float finalY, long throwDuration) throws InterruptedException {
        Path swipePath = new Path();
        swipePath.moveTo(pokeballCoords[0], pokeballCoords[1]);
        swipePath.lineTo(finalX, finalY);

        Log.i(TAG, "Throw: ball=(" + Math.round(pokeballCoords[0]) + "," + Math.round(pokeballCoords[1])
                + "->" + Math.round(finalX) + "," + Math.round(finalY)
                + ") heightPct=" + controller.getThrowHeightPct() + "% throwMs=" + throwDuration
                + (inShadowEncounter ? " [SHADOW]" : ""));

        GestureDescription.Builder gb = new GestureDescription.Builder();
        gb.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, throwDuration));
        dispatchGestureBlocking(gb.build(), "throw");
    }

    /**
     * Fast Catch 2 doigts propre via continueStroke() :
     *   1) Doigt 1 tire l'icône tiroir Pokéball (droite : 0.880w -> 0.775w, zéro conflit avec le geste retour bord gauche)
     *      pendant 150ms avec willContinue=true.
     *   2) Doigt 1 reste IMMOBILE à 0.775w pendant que Doigt 2 lance la Pokéball avec les réglages calibrés à chaud.
     *   3) Après l'impact (~450ms), Doigt 1 relâche -> le tiroir s'ouvre -> tap centre (ferme le tiroir) -> tap Fuite.
     */
    private void performActionFastThrow(float[] pokeballCoords, float finalX, float finalY, long throwDuration) throws InterruptedException {
        final int w = getFullDisplayWidth();
        final int h = getFullDisplayHeight();

        float drawerStartX = w * 0.880f;
        float drawerHoldX = w * 0.775f;
        float drawerY = h * 0.909f;

        Path dragPath = new Path();
        dragPath.moveTo(drawerStartX, drawerY);
        dragPath.lineTo(drawerHoldX, drawerY);

        GestureDescription.StrokeDescription dragStroke =
                new GestureDescription.StrokeDescription(dragPath, 0L, 150L, true);
        GestureDescription.Builder g1 = new GestureDescription.Builder();
        g1.addStroke(dragStroke);

        Log.i(TAG, "FastThrow: drawer=(" + Math.round(drawerStartX) + "->" + Math.round(drawerHoldX) + "," + Math.round(drawerY)
                + ") ball=(" + Math.round(pokeballCoords[0]) + "," + Math.round(pokeballCoords[1])
                + "->" + Math.round(finalX) + "," + Math.round(finalY)
                + ") heightPct=" + controller.getThrowHeightPct() + "% throwMs=" + throwDuration);

        if (!dispatchGestureBlocking(g1.build(), "fastCatchDrag")) {
            Log.w(TAG, "FastThrow phase 1 échouée -> repli sur lancer simple");
            performActionThrow(pokeballCoords, finalX, finalY, throwDuration);
            return;
        }

        Path holdPath = new Path();
        holdPath.moveTo(drawerHoldX, drawerY);
        holdPath.lineTo(drawerHoldX, drawerY);

        Path throwPath = new Path();
        throwPath.moveTo(pokeballCoords[0], pokeballCoords[1]);
        throwPath.lineTo(finalX, finalY);

        long throwStartMs = 30L;
        // Maintenir le doigt tiroir ~550ms après le lâcher pour couvrir l'impact de la balle
        long holdDurationMs = throwStartMs + throwDuration + 550L;

        GestureDescription.Builder g2 = new GestureDescription.Builder();
        g2.addStroke(dragStroke.continueStroke(holdPath, 0L, holdDurationMs, false));
        g2.addStroke(new GestureDescription.StrokeDescription(throwPath, throwStartMs, throwDuration));

        if (!dispatchGestureBlocking(g2.build(), "fastCatchThrow")) {
            Log.w(TAG, "FastThrow phase 2 annulée");
            return;
        }

        // Fermer le tiroir Pokéball (tap centre) puis attendre que le Pokémon entre dans la balle
        // avant d'appuyer sur Fuite (centre exact mesuré live : 0.103w, 0.067h)
        Thread.sleep(380L);
        rawTapBlocking(new RectF(w * 0.46f, h * 0.46f, w * 0.54f, h * 0.54f));
        Thread.sleep(650L);
        rawTapBlocking(new RectF(w * 0.075f, h * 0.048f, w * 0.130f, h * 0.086f));
        Thread.sleep(500L);
    }

    // =========================================================================
    //  Récompenses, Œufs, Menus & Garde-fou Œuf Chance
    // =========================================================================

    private void taskRewardScreen() throws InterruptedException {
        inShadowEncounter = false;
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();

        // Sécurité absolue : sur la fiche Pokémon (classée rewardScreen), les boutons dangereux
        // RECHARGER / ÉVOLUER / PURIFIER / NOUVELLE ATTAQUE sont au-dessus de y=0.87h.
        // On n'autorise JAMAIS un clic au-dessus de y=0.88h : uniquement OK (0.928h) ou X (0.935h) en bas-centre.
        model_clickable.detect(lastScreenShot);
        int clickableIndex = controller.lookForMatchAtClickable(model_clickable, "clickable");
        Log.d(TAG, clickableIndex + " Finding Clickable:" + model_clickable.getDetectionList());
        if (clickableIndex > -1) {
            RectF box = model_clickable.getBoundingBox(clickableIndex);
            if (box != null
                    && box.centerY() >= h * 0.88f && box.centerY() <= h * 0.965f
                    && box.centerX() >= w * 0.35f && box.centerX() <= w * 0.65f) {
                rawTapBlocking(box);
                Thread.sleep(450L);
                return;
            }
            Log.w(TAG, "rewardScreen clickable ignoré hors zone OK/X (protection RECHARGER/ÉVOLUER) : " + box);
        }
        // Fallback déterministe sûr : pilule OK (0.928h) et croix X fiche Pokémon (0.935h)
        Log.i(TAG, "rewardScreen -> tap sûr OK / X bas-centre");
        rawTapBlocking(new RectF(w * 0.45f, h * 0.910f, w * 0.55f, h * 0.946f));
        Thread.sleep(500L);
    }

    private void taskEggScreen() throws InterruptedException {
        performBackAndWait();
        RectF centerBoxDisplay = new RectF(0, 0, getFullDisplayWidth(), getFullDisplayHeight());
        tapBlocking(centerBoxDisplay);
    }

    private void taskMenusScreen() throws InterruptedException {
        model_clickable.detect(lastScreenShot);
        int passengerIndex = controller.lookForMatchAtClickable(model_clickable, "passenger");
        Log.d(TAG, passengerIndex + " Discarding Passenger Screen:" + model_clickable.getDetectionList());
        if (passengerIndex > -1) {
            Log.d(TAG, "run(): */* You're going too fast!");
            int clickableIndex = controller.lookForMatchAtClickable(model_clickable, "clickable");
            if (clickableIndex > -1) {
                RectF box = model_clickable.getBoundingBox(clickableIndex);
                // Sécurité (issues #3/#4) : ne jamais cliquer dans la zone basse de l'écran,
                // où se trouve le bouton "Use a Lucky Egg" de l'écran de progression XP
                if (box != null && box.centerY() > getFullDisplayHeight() * 0.75f) {
                    Log.d(TAG, "Clickable ignoré (zone bouton Œuf chance)");
                } else {
                    tapBlocking(box);
                }
            }
        } else {
            performBackAndWait();
        }
    }

    /**
     * Écran de progression XP / montée de niveau d'amitié (issues #3 et #4) :
     * on NE clique JAMAIS sur "Use a Lucky Egg" — on quitte simplement l'écran.
     */
    private void taskXpProgressScreen() throws InterruptedException {
        Log.d(TAG, "Écran de progression XP : on quitte sans toucher à l'Œuf chance");
        performBackAndWait();
    }

    // =========================================================================
    //  Flux Cadeaux (Ouverture, Envoi, Épinglage & Garde-fou Amitié)
    // =========================================================================

    private void handleGiftPostcardScreen() throws InterruptedException {
        int fullW = getFullDisplayWidth();
        int fullH = getFullDisplayHeight();

        // OCR de la zone bouton (inclut "AJOUTER UN STICKER" + pilule "ENVOYER" ou "OUVRIR")
        String rawBtn = RocketOcrHelper.recognizeRegion(lastScreenShot, 0.14f, 0.73f, 0.86f, 0.892f, 800L);
        String normBtn = TeamRocketPolicy.normalizeOcrText(rawBtn);
        boolean isOpen = normBtn.contains("ouvrir") || normBtn.contains("open");
        boolean isSend = normBtn.contains("envoyer") || normBtn.contains("send") || normBtn.contains("sticker");
        Log.i(TAG, "Carte postale cadeau détectée : ocr=\"" + normBtn + "\" isOpen=" + isOpen + " isSend=" + isSend);

        if (isOpen) {
            if (!controller.shouldGiftOpen() || !GiftPolicy.canOpenGift(service)) {
                Log.i(TAG, "Ouverture cadeau désactivée ou quota atteint ("
                        + GiftPolicy.giftsOpenedToday(service) + "/" + GiftPolicy.MAX_GIFTS_OPENED_PER_DAY + ") -> fermeture X");
                rawTapBlocking(FriendshipAnalyzer.giftCloseXRect(fullW, fullH));
                Thread.sleep(350L);
                return;
            }
        } else {
            // Par défaut (isSend ou OCR vide) : traiter comme envoi
            if (!controller.shouldGiftSend() || !GiftPolicy.canSendGift(service)) {
                Log.i(TAG, "Envoi cadeau désactivé ou quota atteint ("
                        + GiftPolicy.giftsSentToday(service) + "/" + GiftPolicy.MAX_GIFTS_SENT_PER_DAY + ") -> fermeture X");
                rawTapBlocking(FriendshipAnalyzer.giftCloseXRect(fullW, fullH));
                Thread.sleep(350L);
                return;
            }
        }

        // 1. Avant un ENVOI : ajouter un sticker à la carte (au lieu d'épingler systématiquement).
        //    On ne tape QUE sur un sticker POSSÉDÉ (coloré) : les "x0" sont grisés et leur tap
        //    ne sélectionne rien, ce qui laissait la grille ouverte et faisait boucler le bot.
        if (!isOpen && controller.shouldGiftAddSticker()) {
            Log.i(TAG, "Ajout d'un sticker avant l'envoi");
            rawTapBlocking(FriendshipAnalyzer.giftStickerButtonRect(fullW, fullH));
            Thread.sleep(700L);
            rawTapBlocking(FriendshipAnalyzer.giftStickerRecentsTabRect(fullW, fullH));
            Thread.sleep(450L);
            // Capture fraîche de la grille ouverte, puis OCR des compteurs "xN" :
            // on ne tape QUE sur un sticker POSSÉDÉ (x1, x7, x24...). Les "x0" sont ignorés.
            // (La détection HSV de saturation est inutilisable avec Twilight : les stickers
            // grisés paraissent colorés -> le bot tapait des x0 et bouclait.)
            if (captureScreenBlocking() && lastScreenShot != null) {
                RectF countRect = RocketOcrHelper.findMatchingTextRect(lastScreenShot,
                        0.05f, 0.60f, 0.95f, 0.95f,
                        line -> {
                            String t = line.trim().toLowerCase()
                                    .replace(" ", "").replace("×", "x").replace("*", "x");
                            return t.matches("x[1-9][0-9]*"); // xN avec N >= 1 uniquement
                        }, 900L);
                if (countRect != null) {
                    // Le sticker est AU-DESSUS de son compteur "xN" : on vise son corps
                    float cx = countRect.centerX();
                    float cy = countRect.top - lastScreenShot.getHeight() * 0.045f;
                    Log.i(TAG, "Sticker possédé détecté (compteur OCR), tap en " + (int) cx + "," + (int) cy);
                    rawTapBlocking(new RectF(cx - 50, cy - 50, cx + 50, cy + 50));
                    Thread.sleep(600L); // retour auto à la carte avec le sticker collé
                } else {
                    Log.i(TAG, "Aucun sticker possédé (xN>0) -> fermeture grille, envoi sans sticker");
                    rawTapBlocking(FriendshipAnalyzer.giftStickerGridCloseRect(fullW, fullH));
                    Thread.sleep(450L);
                }
            }
        }

        // 2. Cliquer OUVRIR / ENVOYER et incrémenter le bon compteur journalier
        rawTapBlocking(FriendshipAnalyzer.giftActionPillRect(fullW, fullH));
        if (isOpen) {
            GiftPolicy.registerGiftOpened(service);
        } else {
            GiftPolicy.registerGiftSent(service);
        }

        // 3. Skip rapide de l'animation cadeau (Silph Road trick : spam bouton X juste en dessous)
        RectF closeX = FriendshipAnalyzer.giftCloseXRect(fullW, fullH);
        rapidTapBurstBlocking(closeX, 5, 110L, 120L);
        Thread.sleep(350L);
    }

    /**
     * Écran de la liste d'amis : ouvre le profil du premier ami ayant un cadeau disponible.
     * Utilise model_detector_friendship.tflite s'il est présent, sinon FriendshipAnalyzer (HSV).
     */
    private void taskFriendsScreen() throws InterruptedException {
        if (!controller.shouldGiftsEnabled()) return;
        // Quotas journaliers épuisés des deux côtés : ne plus chercher de cadeaux du tout
        // (évite de rouvrir le même cadeau en boucle après "quota atteint -> fermeture X")
        if (!GiftPolicy.canOpenGift(service) && !GiftPolicy.canSendGift(service)) {
            return;
        }
        if (model_friendship != null) {
            model_friendship.detect(lastScreenShot);
            int giftIndex = model_friendship.findClassIndex("gift_available", controller.getDetectorThreshold());
            if (giftIndex > -1) {
                Log.d(TAG, "Cadeau disponible (ML) : ouverture du profil ami");
                tapBlocking(model_friendship.getBoundingBox(giftIndex));
            }
            return;
        }

        RectF giftBox = FriendshipAnalyzer.findAvailableGiftOnFriendsList(lastScreenShot);
        if (giftBox != null) {
            // Ne pas rouvrir un cadeau déjà skippé (échec précédent) : on scrolle pour en trouver un autre
            if (isSkippedGift(giftBox)) {
                Log.i(TAG, "Cadeau skippé (échec précédent) -> scroll pour un autre");
                scrollFriendsList();
                return;
            }
            // Anti-boucle : même cadeau détecté 3x de suite au même endroit = envoi bloqué
            if (lastGiftBox != null
                    && Math.abs(giftBox.centerX() - lastGiftBox.centerX()) < 30
                    && Math.abs(giftBox.centerY() - lastGiftBox.centerY()) < 30) {
                sameGiftCount++;
            } else {
                sameGiftCount = 0;
            }
            lastGiftBox = new RectF(giftBox);
            if (sameGiftCount >= 2) {
                Log.w(TAG, "Même cadeau détecté " + (sameGiftCount + 1) + "x sans succès -> skip + BACK");
                skippedGifts.add(new RectF(giftBox));
                sameGiftCount = 0;
                lastGiftBox = null;
                performBackAndWait();
                return;
            }
            Log.d(TAG, "Cadeau disponible (HSV) : ouverture " + giftBox);
            profileMissCount = 0;
            friendsScrollMissCount = 0;
            tapBlocking(giftBox);
            Thread.sleep(900L); // laisser l'animation d'ouverture du profil ami se terminer
        } else if (lastClass != null && lastClass.startsWith("friend")) {
            if (friendsScrollMissCount >= MAX_EMPTY_FRIEND_SCROLLS) {
                Log.i(TAG, "Aucun cadeau trouvé après " + MAX_EMPTY_FRIEND_SCROLLS + " scrolls : attente calme");
                Thread.sleep(1500L);
                return;
            }
            friendsScrollMissCount++;
            Log.i(TAG, "Aucun cadeau visible : scroll liste d'amis (" + friendsScrollMissCount + "/" + MAX_EMPTY_FRIEND_SCROLLS + ")");
            int w = getFullDisplayWidth();
            int h = getFullDisplayHeight();
            Path scrollPath = new Path();
            scrollPath.moveTo(w * 0.50f, h * 0.78f);
            scrollPath.lineTo(w * 0.50f, h * 0.30f);
            GestureDescription.Builder gb = new GestureDescription.Builder();
            gb.addStroke(new GestureDescription.StrokeDescription(scrollPath, 0, 350L));
            dispatchGestureBlocking(gb.build(), "scrollFriends");
            Thread.sleep(700L);
        }
    }

    /**
     * Profil d'un ami : applique la GiftPolicy avant toute interaction cadeau.
     *
     * Garde-fou amitié : si l'interaction ferait franchir un palier (cœurs d'amitié),
     * on ne fait RIEN et on revient en arrière, pour laisser le niveau se déclencher
     * manuellement avec un Œuf chance (double XP).
     */
    private void taskFriendProfile() throws InterruptedException {
        if (!controller.shouldGiftsEnabled()) {
            performBackAndWait();
            return;
        }

        if (model_friendship != null) {
            model_friendship.detect(lastScreenShot);
            int hearts = 0;
            int count = model_friendship.getDetectionList().size();
            for (int i = 0; i < count; i++) {
                if ("heart_filled".equals(model_friendship.getClassName(i))) hearts++;
            }
            int xpMin = hearts == 0 ? 0 : GiftPolicy.FRIENDSHIP_XP_THRESHOLDS[Math.min(hearts - 1, GiftPolicy.FRIENDSHIP_XP_THRESHOLDS.length - 1)];

            if (controller.shouldFriendshipGuard()
                    && GiftPolicy.wouldLevelUp(xpMin, GiftPolicy.XP_PER_GIFT_INTERACTION)) {
                Log.d(TAG, "Garde-fou amitié (ML) : palier " + hearts + " protégé (Œuf chance manuel)");
                performBackAndWait();
                return;
            }

            if (controller.shouldGiftOpen() && GiftPolicy.canOpenGift(service)) {
                int openIdx = model_friendship.findClassIndex("open_gift", controller.getClickableThreshold());
                if (openIdx > -1) {
                    Log.d(TAG, "Ouverture d'un cadeau reçu (ML)");
                    tapBlocking(model_friendship.getBoundingBox(openIdx));
                    GiftPolicy.registerGiftOpened(service);
                    return;
                }
            }

            if (controller.shouldGiftSend() && GiftPolicy.canSendGift(service)) {
                int sendIdx = model_friendship.findClassIndex("send_gift", controller.getClickableThreshold());
                if (sendIdx > -1) {
                    Log.d(TAG, "Envoi d'un cadeau (ML)");
                    tapBlocking(model_friendship.getBoundingBox(sendIdx));
                    GiftPolicy.registerGiftSent(service);
                }
            }
            return;
        }

        // Fallback déterministe HSV (fonctionne sans model_detector_friendship.tflite)
        FriendshipAnalyzer.HeartAnalysis hearts = FriendshipAnalyzer.analyzeProfileHearts(lastScreenShot);
        Log.d(TAG, "Analyse profil ami (HSV) : " + hearts);

        if (!hearts.rowDetected) {
            profileMissCount++;
            if (profileMissCount < 3) {
                Log.d(TAG, "Profil ami pas encore chargé (tentative " + profileMissCount + "/3), on attend");
                Thread.sleep(450L);
                return;
            }
            profileMissCount = 0;
            Log.d(TAG, "Profil ami non reconnu après 3 tentatives : retour");
            performBackAndWait();
            return;
        }
        profileMissCount = 0;

        if (controller.shouldFriendshipGuard() && hearts.isNearLevelUp()) {
            Log.i(TAG, "Garde-fou amitié (HSV) : palier imminent protégé (Œuf chance manuel)");
            performBackAndWait();
            return;
        }

        boolean canDoAnyGift = (controller.shouldGiftOpen() && GiftPolicy.canOpenGift(service))
                || (controller.shouldGiftSend() && GiftPolicy.canSendGift(service));

        if (canDoAnyGift && FriendshipAnalyzer.isGiftButtonActive(lastScreenShot)) {
            Log.i(TAG, "Bouton cadeau actif (HSV) : tap CADEAU");
            tapBlocking(FriendshipAnalyzer.giftButtonRect(getFullDisplayWidth(), getFullDisplayHeight()));
            Thread.sleep(900L);
        } else {
            Log.d(TAG, "Bouton cadeau inactif ou quota atteint : retour");
            performBackAndWait();
        }
    }

    // =========================================================================
    //  Team GO Rocket (Dialogue OCR, Sélection Équipe, Combat, Sauvetage)
    // =========================================================================

    /**
     * Team GO Rocket : dialogue pré-combat -> OCR de la phrase + avance vers l'équipe.
     */
    private void taskRocketDialogueScreen() throws InterruptedException {
        if (!controller.shouldRocketBattleEnabled()) return;
        rocketShieldsRemaining = 2;
        RocketOcrHelper.OcrResult ocr = RocketOcrHelper.recognizeTaunt(lastScreenShot, 1200L);
        if (ocr.normalizedText.contains("sbire") || ocr.normalizedText.contains("combat")
                || ocr.normalizedText.contains("mes ") || ocr.normalizedText.contains("les ")) {
            rocketGameIsFrench = true;
        }
        if (ocr.opponentType != TeamRocketPolicy.RocketOpponentType.UNKNOWN) {
            activeRocketType = ocr.opponentType;
        }
        String[] counters = TeamRocketPolicy.recommendedCounters(activeRocketType);
        Log.i(TAG, "Rocket OCR taunt=\"" + ocr.normalizedText + "\" -> type=" + activeRocketType
                + ", counters=" + Arrays.toString(counters));

        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();
        // Si le bouton vert COMBAT est visible (écran 2), toujours cliquer COMBAT (jamais proche du bouton X !)
        if (RocketAnalyzer.hasDialogueCombatButton(lastScreenShot)) {
            Log.i(TAG, "Bouton COMBAT détecté -> tap COMBAT");
            rawTapBlocking(RocketAnalyzer.dialogueCombatButtonRect(w, h));
        } else {
            // Écran 1 (bandeau d'intro) : tap en zone basse sûre (bien au-dessus du X à 0.941h)
            rawTapBlocking(new RectF(w * 0.30f, h * 0.78f, w * 0.70f, h * 0.85f));
        }
        Thread.sleep(600L);
    }

    /**
     * Team GO Rocket : écran d'équipe -> parcourt les équipes de combat enregistrées (OCR du titre)
     * pour sélectionner une équipe correspondant aux types contres recommandés avant de valider.
     */
    private void taskRocketPartyScreen() throws InterruptedException {
        if (!controller.shouldRocketBattleEnabled()) return;
        rocketShieldsRemaining = 2;
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();

        String[] counters = TeamRocketPolicy.recommendedCounters(activeRocketType);
        Locale queryLocale = rocketGameIsFrench ? Locale.FRENCH : Locale.getDefault();
        String searchQuery = TeamRocketPolicy.buildCounterSearchQuery(activeRocketType, queryLocale);
        Log.i(TAG, "Équipe Rocket pour " + activeRocketType
                + " -> contres=" + Arrays.toString(counters)
                + " filtre=\"" + searchQuery + "\"");

        if (activeRocketType != TeamRocketPolicy.RocketOpponentType.UNKNOWN) {
            selectMatchingSavedParty(w, h);
        }

        rawTapBlocking(RocketAnalyzer.usePartyButtonRect(w, h));
        Thread.sleep(800L);
    }

    private void selectMatchingSavedParty(int w, int h) throws InterruptedException {
        String currentTitle = RocketOcrHelper.recognizeRegion(lastScreenShot, 0.12f, 0.565f, 0.84f, 0.625f, 800L);
        String prevNorm = TeamRocketPolicy.normalizeOcrText(currentTitle);
        Log.i(TAG, "Équipe initiale affichée : \"" + prevNorm + "\"");

        if (TeamRocketPolicy.partyNameMatchesCounters(currentTitle, activeRocketType)) {
            Log.i(TAG, "L'équipe actuelle correspond déjà aux contres de " + activeRocketType);
            return;
        }

        int swipesMoved = 0;
        boolean matched = false;
        for (int attempt = 0; attempt < 6; attempt++) {
            GestureDescription.Builder gb = new GestureDescription.Builder();
            gb.addStroke(new GestureDescription.StrokeDescription(
                    RocketAnalyzer.buildNextPartySwipePath(w, h), 0, 260L));
            if (!dispatchGestureBlocking(gb.build(), "nextRocketParty")) break;
            Thread.sleep(450L);

            if (!captureScreenBlocking() || !RocketAnalyzer.isRocketPartyScreen(lastScreenShot)) {
                return;
            }

            String nextTitle = RocketOcrHelper.recognizeRegion(lastScreenShot, 0.12f, 0.565f, 0.84f, 0.625f, 800L);
            String nextNorm = TeamRocketPolicy.normalizeOcrText(nextTitle);
            Log.i(TAG, "Équipe après swipe #" + (attempt + 1) + " : \"" + nextNorm + "\"");

            if (nextNorm.equals(prevNorm)) {
                // Fin de la liste des équipes enregistrées
                break;
            }
            swipesMoved++;
            prevNorm = nextNorm;

            if (TeamRocketPolicy.partyNameMatchesCounters(nextTitle, activeRocketType)) {
                Log.i(TAG, "Équipe contre trouvée : \"" + nextTitle + "\" pour " + activeRocketType);
                matched = true;
                break;
            }
        }

        // Si aucune équipe nommée ne correspond, revenir à "Équipe précédente"
        if (!matched && swipesMoved > 0) {
            Log.i(TAG, "Aucune équipe nommée trouvée -> retour à l'équipe précédente (" + swipesMoved + " swipes)");
            for (int i = 0; i < swipesMoved; i++) {
                GestureDescription.Builder gb = new GestureDescription.Builder();
                gb.addStroke(new GestureDescription.StrokeDescription(
                        RocketAnalyzer.buildPrevPartySwipePath(w, h), 0, 240L));
                dispatchGestureBlocking(gb.build(), "prevRocketParty");
                Thread.sleep(320L);
            }
        }
    }

    /**
     * Team GO Rocket : boucle de combat rapide (fast attacks, attaques chargées 1 ou 2 slots + mini-jeu,
     * boucliers selon TeamRocketPolicy).
     */
    private void taskRocketBattleScreen() throws InterruptedException {
        if (!controller.shouldRocketBattleEnabled()) return;
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();

        // 1. Bouclier si attaque chargée adverse détectée
        if (RocketAnalyzer.isShieldPromptVisible(lastScreenShot)
                && TeamRocketPolicy.shouldUseShield(controller.getShieldPolicy(), activeRocketType, rocketShieldsRemaining)) {
            Log.i(TAG, "Combat Rocket : utilisation d'un bouclier (restants avant=" + rocketShieldsRemaining + ")");
            rawTapBlocking(RocketAnalyzer.shieldButtonRect(w, h));
            rocketShieldsRemaining--;
            Thread.sleep(2200L);
            return;
        }

        // 2. Attaque chargée prête (vérifie les 2 slots gauche/droite ET le slot central) -> tap + balayage mini-jeu
        RectF readyCharged = RocketAnalyzer.findReadyChargedMoveRect(lastScreenShot);
        if (readyCharged != null) {
            Log.i(TAG, "Combat Rocket : attaque chargée prête à " + readyCharged + " -> tap + balayage");
            rawTapBlocking(readyCharged);
            Thread.sleep(600L);
            Path sweep = RocketAnalyzer.buildUniversalChargedSweepPath(w, h);
            GestureDescription.Builder gb = new GestureDescription.Builder();
            gb.addStroke(new GestureDescription.StrokeDescription(sweep, 0, 3400L));
            dispatchGestureBlocking(gb.build(), "chargedSweep");
            Thread.sleep(350L);
            return;
        }

        // 3. Rafale de 4 taps d'attaque immédiate (zone haute sûre)
        rapidTapBurstBlocking(RocketAnalyzer.fastAttackTapRect(w, h), 4, 210L, 0L);
    }

    /** Team GO Rocket : écran récompenses -> active inShadowEncounter pour protéger le Pokémon obscur. */
    private void taskRocketRewardScreen() throws InterruptedException {
        inShadowEncounter = true;
        if (!controller.shouldRocketBattleEnabled()) return;
        int w = getFullDisplayWidth();
        int h = getFullDisplayHeight();
        rawTapBlocking(RocketAnalyzer.rescuePokemonButtonRect(w, h));
        Thread.sleep(800L);
    }
}
