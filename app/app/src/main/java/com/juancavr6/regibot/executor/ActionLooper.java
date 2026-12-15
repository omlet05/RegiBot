package com.juancavr6.regibot.executor;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.Log;
import android.view.Display;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.juancavr6.regibot.controller.GiftPolicy;
import com.juancavr6.regibot.controller.SettingsController;
import com.juancavr6.regibot.ml.ModelHandler;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.services.FloatingMenuService;
import com.juancavr6.regibot.utils.CrashLogger;
import com.juancavr6.regibot.utils.CustomUtils;

import java.io.IOException;

public class ActionLooper implements Runnable {

    private final String TAG = "ActionLooper";
    //AccessibilityService reference
    private final  ActionService service;

    //Running flags
    private boolean isRunning;
    private boolean isPaused;

    //Models instances
    private ModelHandler.Detector
            model_map,
            model_encounter,
            model_clickable;
    private ModelHandler.Classifier model_classifier;
    private ModelHandler.Predictor model_predictor;
    // Détecteur optionnel pour la feature cadeaux (cœurs d'amitié, boutons cadeau).
    // Si l'asset model_detector_friendship.tflite est absent, la feature est désactivée.
    private ModelHandler.Detector model_friendship;

    //Settings Controller instance
    private final SettingsController controller ;

    //Last screenshot made
    public Bitmap lastScreenShot;


    //Thread locker
    private final Object lock = new Object();



    public ActionLooper(ActionService service){
        this.service = service;
        this.controller = SettingsController.getInstance(service);

    }
    @Override
    public void run() {
        try {
            if(model_map==null) loadModels();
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
            while (isRunning){
                if(!isPaused){
                    // Boucle résiliente (issue #1 "Stops randomly") : une erreur ne doit pas
                    // tuer le thread, sinon le bot s'arrête définitivement jusqu'au redémarrage
                    try {
                        // Recharger les réglages à chaque cycle pour appliquer les changements à chaud
                        controller.reloadAllValues();

                        Thread.sleep(controller.getCycleInterval());

                        captureScreen();
                        synchronized(lock){lock.wait(controller.getWaitTimeout());} // Wait for screenshot

                        if(lastScreenShot != null && model_classifier != null){

                            model_classifier.classify(lastScreenShot);
                            Log.d(TAG,"run(): Class  " + model_classifier.getClassName(0) + " " + model_classifier.getScore(0) );

                            if(controller.isValidClassification(model_classifier)){
                                switch (model_classifier.getClassName(0)){
                                    case "mapScreen":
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
                                        taskMenusScreen();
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
                                    default:
                                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                                        break;
                                }

                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (Throwable t) {
                        // Ne jamais tuer la boucle : log et on continue au cycle suivant
                        CrashLogger.logCrash(t);
                        Log.e(TAG, "Cycle error (ignored, loop continues)", t);
                    }
                }
            }
        } catch (Throwable t) {
            CrashLogger.logCrash(t);
            Log.e(TAG, "ActionLooper CRASHED", t);
        }
    }


    public void loadModels(){

        CrashLogger.log("Called loadModels");
        model_map = ModelHandler.buildDetector
           (service, "model_detector_map_v2.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_map");
        model_encounter = ModelHandler.buildDetector
           (service, "model_detector_encounter.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_encounter");
        model_clickable = ModelHandler.buildDetector
           (service, "model_detector_clickable_v2.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_clickable");
        model_classifier = ModelHandler.buildClassifier
           (service, "model_classifier_screen_v5.tflite",controller.getMaxResults());
        CrashLogger.log("Loaded model_classifier");
        model_predictor = ModelHandler.buildPredictor
                (service,"predictor.tflite");
        CrashLogger.log("Loaded model_predictor");
        // Optionnel : absent tant que le modèle n'est pas fourni/entraîné
        model_friendship = ModelHandler.buildDetector
                (service, "model_detector_friendship.tflite", controller.getMaxResults());
        CrashLogger.log("Loaded model_friendship: " + (model_friendship != null));
    }
    public void pause(){ this.isPaused=true; }
    public void resume(){ this.isPaused=false; }
    public void stop(){ this.isRunning=false; }

    private void taskMapScreen() throws InterruptedException{
        model_map.detect(lastScreenShot);
        Log.d(TAG , "run(): Scanning the map : " + model_map.getDetectionList().toString());
        int objectMatchIndex = controller.lookForMatchAtMap(model_map);
        if(objectMatchIndex > -1){
            Log.d(TAG,"run(): Proceeding with: " + model_map.getClassName(objectMatchIndex));
            performActionTap(model_map.getBoundingBox(objectMatchIndex));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
        }
    }
    private void taskPokestopScreen() throws InterruptedException{
        performActionSpinDisc();
        synchronized(lock){lock.wait(controller.getWaitTimeout());}
    }
    private void taskEncounterScreen() throws InterruptedException{
        final float[] pokeballCoords = resolvePokeballCoords();

        if(pokeballCoords[1] != 0.0f){
            // Hold the Pokeball and look for the bounding box
            service.mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    performActionHold(pokeballCoords);
                }
            });
            service.mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    captureScreen();
                }},50);
            synchronized(lock){lock.wait(controller.getWaitTimeout());}

            model_encounter.detect(lastScreenShot);
            Log.d(TAG,"run(): Finding BoundingBox " + model_encounter.getDetectionList());

            int boundingBoxIndex = controller.lookForMatchAtEncounter(model_encounter,"boundingBox");
            int dynamicBoxIndex = controller.lookForMatchAtEncounter(model_encounter,"dynamicBox");

            // If both bounding box and dynamic box are found, proceed with the throw
            if(boundingBoxIndex > -1 && dynamicBoxIndex > -1){

                manageThrow(boundingBoxIndex,pokeballCoords);

            }
        }
    }
    private void taskRewardScreen() throws InterruptedException{
        model_clickable.detect(lastScreenShot);
        int clickableIndex = controller.lookForMatchAtClickable(model_clickable,"clickable");
        Log.d(TAG,clickableIndex + " Finding Clickable:" + model_clickable.getDetectionList());
        if (clickableIndex > -1){
            Log.d(TAG,"run(): Clickable Found! ");
            performActionTap(model_clickable.getBoundingBox(clickableIndex));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
        }
    }
    private void taskEggScreen() {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        RectF centerBoxDisplay = new RectF(0,0,service.displayWidth,service.displayHeight);
        performActionTap(centerBoxDisplay);
    }
    private void taskMenusScreen() throws InterruptedException {
        model_clickable.detect(lastScreenShot);
        int passengerIndex = controller.lookForMatchAtClickable(model_clickable,"passenger");
        Log.d(TAG,passengerIndex + " Discarding Passenger Screen:" + model_clickable.getDetectionList());
        if (passengerIndex > -1){
            Log.d(TAG,"run(): */* You're going too fast! ");
            int clickableIndex = controller.lookForMatchAtClickable(model_clickable,"clickable");
            Log.d(TAG,clickableIndex + " Finding Clickable:" + model_clickable.getDetectionList());
            if (clickableIndex > -1){
                RectF box = model_clickable.getBoundingBox(clickableIndex);
                // Sécurité (issues #3/#4) : ne jamais cliquer dans la zone basse de l'écran,
                // où se trouve le bouton "Use a Lucky Egg" de l'écran de progression XP
                if (box != null && box.centerY() > service.displayHeight * 0.75f) {
                    Log.d(TAG, "Clickable ignoré (zone bouton Œuf chance)");
                } else {
                    Log.d(TAG,"run(): Clickable Found! ");
                    performActionTap(box);
                    synchronized(lock){lock.wait(controller.getWaitTimeout());}
                }
            }
        }else service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    /**
     * Écran de progression XP / montée de niveau d'amitié (issues #3 et #4) :
     * on NE clique JAMAIS sur "Use a Lucky Egg" — on quitte simplement l'écran.
     * La montée de niveau doit rester manuelle (Œuf chance) ou gérée par la GiftPolicy.
     */
    private void taskXpProgressScreen() throws InterruptedException {
        Log.d(TAG, "Écran de progression XP : on quitte sans toucher à l'Œuf chance");
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        synchronized(lock){lock.wait(controller.getWaitTimeout());}
    }

    private void captureScreen (){
        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, new AccessibilityService.TakeScreenshotCallback() {
            @Override
            public void onSuccess(@NonNull AccessibilityService.ScreenshotResult screenshotResult) {

                try {
                    Log.w(TAG, "Screen Capture Completed");
                    Bitmap screenShot = Bitmap.wrapHardwareBuffer
                            (screenshotResult.getHardwareBuffer(), screenshotResult.getColorSpace());
                    screenShot = screenShot.copy(Bitmap.Config.ARGB_8888, true);

                    lastScreenShot = screenShot;
                    screenshotResult.getHardwareBuffer().close();
                    synchronized (lock) {
                        lock.notify();
                    }
                } catch (IllegalArgumentException e) {
                    Log.e(TAG, "Capture conversion Failed");                }

            }

            @Override
            public void onFailure(int i) {
                Log.e(TAG, "Capture Failed");
                synchronized (lock) {
                    lock.notify();
                }
            }
        });

    }
    private void performActionTap(RectF boundingBox) {

        int x = Math.round(boundingBox.centerX());
        int y = Math.round(boundingBox.centerY());

        if(!CustomUtils.isValidSectionForTap(x,y, service.displayWidth, service.displayHeight))
            return;

        Path swipePath = new Path();
        swipePath.moveTo(x, y);
        swipePath.lineTo(x, y);

        Log.v(TAG,"Tapping -->" + x + " , " + y);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 10));
        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                synchronized(lock){lock.notify();}

            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                synchronized(lock){lock.notify();}

            }
        }, null);

    }
    private void performActionSpinDisc() {

        int x = Math.round((float)service.displayWidth/2);
        int y = Math.round((float)service.displayHeight/2);

        Path swipePath = new Path();
        swipePath.moveTo(x, y);
        swipePath.lineTo(x+200, y);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 300));

        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                try {
                    Thread.sleep(1000);
                }catch (InterruptedException e){Thread.currentThread().interrupt();}

                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);

                synchronized(lock){lock.notify();}


            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                synchronized(lock){lock.notify();}

            }
        }, null);
    }
    private void performActionHold(float[] coords) {

        int x = Math.round(coords[0]);
        int y = Math.round(coords[1]);
        Path swipePath = new Path();
        swipePath.moveTo(x, y);
        swipePath.lineTo(x, y);
        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 0, 4000));

        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                //synchronized(lock){lock.notify();}

            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.e(TAG,"Gesture Hold Cancelled " + gestureDescription.toString());
                //synchronized(lock){lock.notify();}

            }
        }, null);


    }
    private void performActionThrow(float[] pokeballCoords,RectF boundingBox ,float deltaY, long duration){
        Path swipePath = new Path();
        swipePath.moveTo(pokeballCoords[0], pokeballCoords[1]);
        float finalX = boundingBox.centerX();
        float finalY = pokeballCoords[1]+deltaY;
        swipePath.lineTo(finalX, finalY);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 50, Math.round(duration*controller.getThrowBoostDurationFactor())));

        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);

                synchronized(lock){lock.notify();}

            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);

                synchronized(lock){lock.notify();}

            }
        }, null);
    }
    private void performActionFastThrow(float[] pokeballCoords,RectF boundingBox ,float deltaY, long duration){

        Path swipePath = new Path();
        swipePath.moveTo(pokeballCoords[0], pokeballCoords[1]);
        float finalX = boundingBox.centerX();
        float finalY = pokeballCoords[1]+deltaY;
        swipePath.lineTo(finalX, finalY);

        Path berryPath = new Path();
        berryPath.moveTo(service.displayWidth/8f, service.displayHeight-(service.displayHeight/16f));
        berryPath.lineTo(service.displayWidth/8f, service.displayHeight/2f);

        GestureDescription.Builder gestureBuilder = new GestureDescription.Builder();
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(berryPath, 20, 400));
        gestureBuilder.addStroke(new GestureDescription.StrokeDescription(swipePath, 40, Math.round(duration*controller.getThrowBoostDurationFactor())));


        service.dispatchGesture(gestureBuilder.build(), new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);

                // Los timings son puro freestyle
                service.mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    }},700);
                service.mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    }},1000);


            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.e(TAG,"Gesture FastThrow Cancelled " + gestureDescription.toString());

                synchronized(lock){lock.notify();}

            }
        }, null);
    }

    /**
     * Écran de la liste d'amis : ouvre le profil du premier ami ayant un cadeau disponible.
     */
    private void taskFriendsScreen() throws InterruptedException {
        if (!controller.shouldGiftsEnabled()) return;
        if (model_friendship == null) {
            Log.w(TAG, "Modèle friendship absent : feature cadeaux inactive");
            return;
        }
        model_friendship.detect(lastScreenShot);
        int giftIndex = model_friendship.findClassIndex("gift_available", controller.getDetectorThreshold());
        if (giftIndex > -1) {
            Log.d(TAG, "Cadeau disponible : ouverture du profil ami");
            performActionTap(model_friendship.getBoundingBox(giftIndex));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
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
        if (!controller.shouldGiftsEnabled() || model_friendship == null) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
            return;
        }
        model_friendship.detect(lastScreenShot);

        // Niveau d'amitié = nombre de cœurs remplis (0..4)
        int hearts = 0;
        int count = model_friendship.getDetectionList().size();
        for (int i = 0; i < count; i++) {
            if ("heart_filled".equals(model_friendship.getClassName(i))) hearts++;
        }
        int xpMin = hearts == 0 ? 0 : GiftPolicy.FRIENDSHIP_XP_THRESHOLDS[hearts - 1];

        if (controller.shouldFriendshipGuard()
                && GiftPolicy.wouldLevelUp(xpMin, GiftPolicy.XP_PER_GIFT_INTERACTION)) {
            Log.d(TAG, "Garde-fou amitié : palier " + hearts + " protégé (Œuf chance manuel), aucune interaction");
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
            return;
        }

        // Priorité : ouvrir un cadeau reçu
        if (controller.shouldGiftOpen() && GiftPolicy.canOpenGift(service)) {
            int openIdx = model_friendship.findClassIndex("open_gift", controller.getClickableThreshold());
            if (openIdx > -1) {
                Log.d(TAG, "Ouverture d'un cadeau reçu");
                performActionTap(model_friendship.getBoundingBox(openIdx));
                GiftPolicy.registerGiftOpened(service);
                synchronized(lock){lock.wait(controller.getWaitTimeout());}
                return;
            }
        }

        // Sinon : envoyer un cadeau
        if (controller.shouldGiftSend() && GiftPolicy.canSendGift(service)) {
            int sendIdx = model_friendship.findClassIndex("send_gift", controller.getClickableThreshold());
            if (sendIdx > -1) {
                Log.d(TAG, "Envoi d'un cadeau");
                performActionTap(model_friendship.getBoundingBox(sendIdx));
                GiftPolicy.registerGiftSent(service);
                synchronized(lock){lock.wait(controller.getWaitTimeout());}
            }
        }
    }

    private float[] resolvePokeballCoords() {
        final float[] coords = new float[2];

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

                if (CustomUtils.isValidSectionForPokeball(centerX, centerY, service.displayWidth, service.displayHeight)) {
                    coords[0] = centerX;
                    coords[1] = centerY;

                    if (controller.shouldSaveCoords()) {
                        controller.setPokeballCoords(coords);
                    }
                    Log.d(TAG, "run(): Using detected Pokeball coords");
                    return coords;
                }
            }

            // fallback to fixed coords if detection failed
            Log.d(TAG, "run(): Using (fallback) fixed Pokeball coords");
            return getFixedCoords();
        }
        Log.d(TAG, "run(): Using saved Pokeball coords");
        return controller.getPokeballCoords();
    }
    private float[] getFixedCoords() {
        return new float[] {
                service.displayWidth / 2f,
                service.displayHeight - (service.displayHeight / 16f)
        };
    }
    private void manageThrow(int boundingBoxIndex,float[] pokeballCoords) throws InterruptedException {
        RectF boundingBox = model_encounter.getBoundingBox(boundingBoxIndex);
        float[] input = {boundingBox.centerX(),boundingBox.centerY(),
                boundingBox.width(),boundingBox.height()};
        float[] normalizedInput = model_predictor.getNormalizedInput(
                service.displayWidth,service.displayHeight,input);

        model_predictor.predict(normalizedInput);

        if(controller.shouldFastCatch()){
            performActionTap(new RectF(0,0,service.displayWidth,service.displayHeight));
            synchronized(lock){lock.wait(controller.getWaitTimeout());}

            service.mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    performActionFastThrow(pokeballCoords, boundingBox,
                            model_predictor.getDenormalizedDeltaY(service.displayHeight),
                            (long)model_predictor.getDenormalizedDuration());
                }},500);
            Thread.sleep(1700);
        }
        else{
            performActionThrow(pokeballCoords, boundingBox,
                    model_predictor.getDenormalizedDeltaY(service.displayHeight),
                    (long)model_predictor.getDenormalizedDuration());
            synchronized(lock){lock.wait(controller.getWaitTimeout());}
        }
    }
}
