package com.juancavr6.regibot.controller;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import com.juancavr6.regibot.R;
import com.juancavr6.regibot.ui.UIActionElement;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class SettingsValuesProvider {

    private static SettingsValuesProvider instance;

    private Context context;

    private final List<UIActionElement> UI_PRIORITY_LIST = new ArrayList<>();

    public static final boolean FAST_CATCH = true; // Activate fast catch
    public static final boolean CURVEBALL_THROW = false; // Activate curveball (spin) throw
    public static final boolean FIXED_POKEBALL = true; // Activate fixed pokeball
    public static final boolean THROW_BOOST = true;  // Activate throw boost
    public static final boolean SAVE_COORDS = false;  // Activate throw boost

    public static final int CYCLE_INTERVAL = 600;// Pause time between cycles
    public static final int WAIT_TIMEOUT = 5000;// Max thread wait time
    public static final int MAX_RESULTS = 10; // Max number of results in one detection
    public static final float BOOST_VALUE = 0.2f; // Percentage of boost to apply to the throw
    public static final int THROW_HEIGHT_PCT = 54; // Proven bullseye on Pixel 10 Pro XL (1080x2404)
    public static final int THROW_DURATION_MS = 180; // Proven bullseye on Pixel 10 Pro XL (1080x2404)

    public static final float THRESHOLD_CLASSIFIER = 0.5f;// Minimun score to take class as valid
    public static final float THRESHOLD_DETECTOR = 0.2f;// Minimun score to take object as valid
    public static final float THRESHOLD_BOX = 0.35f ;// Minimun score to take encounter box object as valid
    public static final float THRESHOLD_POKEBALL = 0.75f ;// Minimun score to take encounter pokeball object as valid
    public static final float THRESHOLD_CLICKABLE = 0.2f ;// Minimun score to take clickable as valid

    public static final float THRESHOLD_PASSENGER = 0.8f ;// Minimun score to take paseenger screen as valid

    public static final boolean AUTO_CORRECT_REWARDSCREEN = true;// Should correct the reward screen score validation
    public static final boolean AUTO_CORRECT_MENUSSCREEN = true;// Should correct the menus screen score validation

    public static final boolean GIFTS_ENABLED = false; // Master toggle for gift send/open automation
    public static final boolean GIFT_SEND = true; // Send gifts to friends
    public static final boolean GIFT_OPEN = true; // Open received gifts
    public static final boolean GIFT_PIN_POSTCARD = true; // Pin postcard before sending/opening
    public static final boolean FRIENDSHIP_GUARD = true; // Never cross a friendship level (keep it for a manual Lucky Egg)
    public static final boolean ROCKET_BATTLE_ENABLED = false; // Master toggle for Team GO Rocket battle automation
    public static final boolean AUTO_INCUBATE_EGGS = true; // Automatically incubate eggs after hatching (never buys incubators)
    public static final String ROCKET_SHIELD_POLICY = TeamRocketPolicy.ShieldPolicy.ALWAYS.name();
    public static final String ENCOUNTER_BALL_TYPE = EncounterPolicy.BallType.DEFAULT.name();
    public static final String ENCOUNTER_BERRY_TYPE = EncounterPolicy.BerryType.NONE.name();

    public static final int CATEGORY_GENERAL = 0;
    public static final int CATEGORY_THRESHOLD = 1;

    private SettingsValuesProvider( Context context){

        UI_PRIORITY_LIST.add(new UIActionElement("actionElement_pokestop","vector_pokestop",
                R.string.actionElement_pokestop,true));
        UI_PRIORITY_LIST.add(new UIActionElement("actionElement_pokemon","vector_pokemon",
                R.string.actionElement_pokemon,true));
        UI_PRIORITY_LIST.add(new UIActionElement("actionElement_rocket","vector_rocketstop",
                R.string.actionElement_rocket,false));

        this.context = context;
    }

    public static SettingsValuesProvider getInstance(Context context){
        if (instance == null) {
            instance = new SettingsValuesProvider(context.getApplicationContext());
        }
        return instance;
    }

    public void loadOnPreferences(Context context, int category){

        switch (category){
            case CATEGORY_GENERAL:
                setCycleInterval(CYCLE_INTERVAL);
                setWaitTimeout(WAIT_TIMEOUT);
                setMaxResults(MAX_RESULTS);
                setBoostValue(BOOST_VALUE);
                setThrowHeightPct(THROW_HEIGHT_PCT);
                setThrowDurationMs(THROW_DURATION_MS);
                break;

            case CATEGORY_THRESHOLD:
                setClassifierThreshold(THRESHOLD_CLASSIFIER);
                setDetectorThreshold(THRESHOLD_DETECTOR);
                setPokeballThreshold(THRESHOLD_POKEBALL);
                setClickableThreshold(THRESHOLD_CLICKABLE);
                setBoxThreshold(THRESHOLD_BOX);
                setPassengerThreshold(THRESHOLD_PASSENGER);
                break;
            default:
                break;
        }

    }

    public List<UIActionElement> getUiPriorityList(){
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        Gson gson = new Gson();
        String json = sharedPreferences.getString(context.getString(R.string.preferences_key_priority_list), "");
        Type type = new TypeToken<List<UIActionElement>>() {}.getType();
        List<UIActionElement> list = gson.fromJson(json, type);

        return json.isEmpty() ? UI_PRIORITY_LIST : list;
    }

    public void setUiPriorityList(List<UIActionElement> list){
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        Gson gson = new Gson();
        String json = gson.toJson(list);

        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(context.getString(R.string.preferences_key_priority_list), json);
        editor.apply();

    }

    public boolean shouldFastCatch() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_fast_catch),FAST_CATCH);
    }
    public void setFastCatch(boolean fastCatch) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putBoolean(context.getString(R.string.preferences_key_fast_catch),fastCatch);
        editor.apply();

    }

    public boolean shouldCurveballThrow() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_curveball_throw), CURVEBALL_THROW);
    }
    public void setCurveballThrow(boolean curveballThrow) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_curveball_throw), curveballThrow).apply();
    }

    public boolean shouldFixedPokeball() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_fixed_pokeball),FIXED_POKEBALL);
    }
    public void setFixedPokeball(boolean fixedPokeball) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putBoolean(context.getString(R.string.preferences_key_fixed_pokeball),fixedPokeball);
        editor.apply();

    }

    public boolean shouldThrowBoost() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_throw_boost),THROW_BOOST);
    }
    public void setThrowBoost(boolean throwBoost) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putBoolean(context.getString(R.string.preferences_key_throw_boost),throwBoost);
        editor.apply();
    }

    public boolean shouldSaveCoords() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_save_coords),SAVE_COORDS);
    }
    public void setSaveCoords(boolean saveCoords) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putBoolean(context.getString(R.string.preferences_key_save_coords),saveCoords);
        editor.apply();
    }

    public int getCycleInterval() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return Integer.parseInt(sharedPreferences.getString(
               context.getString(R.string.preferences_key_cycle_interval),""+CYCLE_INTERVAL));
    }
    public void setCycleInterval(int cycleInterval) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putString(context.getString(R.string.preferences_key_cycle_interval),""+cycleInterval);
        editor.apply();

    }

    public int getWaitTimeout() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return Integer.parseInt(sharedPreferences.getString(
                context.getString(R.string.preferences_key_wait_timeout),""+WAIT_TIMEOUT));
    }
    public void setWaitTimeout(int waitTimeout) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putString(context.getString(R.string.preferences_key_wait_timeout),""+waitTimeout);
        editor.apply();
    }

    public int getMaxResults() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return Integer.parseInt(sharedPreferences.getString(
                context.getString(R.string.preferences_key_max_results),""+MAX_RESULTS));
    }
    public void setMaxResults(int maxResults) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putString(context.getString(R.string.preferences_key_max_results),""+maxResults);
        editor.apply();
    }

    public float getBoostValue() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        int value = sharedPreferences.getInt(
                context.getString(R.string.preferences_key_boost_value),-1);
        return value == -1 ? BOOST_VALUE : value/100f;
    }
    public void setBoostValue(float boostValue) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_boost_value),((int)(boostValue*100)));
        editor.apply();
    }

    public int getThrowHeightPct() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getInt(context.getString(R.string.preferences_key_throw_height_pct), THROW_HEIGHT_PCT);
    }
    public void setThrowHeightPct(int pct) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putInt(context.getString(R.string.preferences_key_throw_height_pct), pct).apply();
    }

    public int getThrowDurationMs() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getInt(context.getString(R.string.preferences_key_throw_duration_ms), THROW_DURATION_MS);
    }
    public void setThrowDurationMs(int ms) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putInt(context.getString(R.string.preferences_key_throw_duration_ms), ms).apply();
    }

    public float getClassifierThreshold() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        int threshold = sharedPreferences.getInt(
               context.getString(R.string.preferences_key_threshold_classifier),-1);
       return threshold == -1 ? THRESHOLD_CLASSIFIER : threshold/100f;
    }
    public void setClassifierThreshold(float classifierThreshold) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_threshold_classifier),((int)(classifierThreshold*100)));
        editor.apply();
    }

    public float getDetectorThreshold() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        int threshold = sharedPreferences.getInt(
                context.getString(R.string.preferences_key_threshold_detector),-1);
        return threshold == -1 ? THRESHOLD_DETECTOR : threshold/100f;
    }
    public void setDetectorThreshold(float detectorThreshold) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_threshold_detector),((int)(detectorThreshold*100)));
        editor.apply();
    }

    public float getPokeballThreshold() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        int threshold = sharedPreferences.getInt(
                context.getString(R.string.preferences_key_threshold_pokeball),-1);
        return threshold == -1 ? THRESHOLD_POKEBALL : threshold/100f;
    }
    public void setPokeballThreshold(float pokeballThreshold) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_threshold_pokeball),((int)(pokeballThreshold*100)));
        editor.apply();
    }

    public float getClickableThreshold() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        int threshold = sharedPreferences.getInt(
                context.getString(R.string.preferences_key_threshold_clickable),-1);
        return threshold == -1 ? THRESHOLD_CLICKABLE : threshold/100f;
    }
    public void setClickableThreshold(float clickableThreshold) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_threshold_clickable),((int)(clickableThreshold*100)));
        editor.apply();
    }

    public float getBoxThreshold() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        int threshold = sharedPreferences.getInt(
                context.getString(R.string.preferences_key_threshold_box),-1);
        return threshold == -1 ? THRESHOLD_BOX : threshold/100f;
    }
    public void setBoxThreshold(float boxThreshold) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_threshold_box),((int)(boxThreshold*100)));
        editor.apply();
    }

    public float getPassengerThreshold() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        int threshold = sharedPreferences.getInt(
                context.getString(R.string.preferences_key_threshold_passenger),-1);
        return threshold == -1 ? THRESHOLD_PASSENGER : threshold/100f;
    }
    public void setPassengerThreshold(float passengerThreshold) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putInt(context.getString(R.string.preferences_key_threshold_passenger),((int)(passengerThreshold*100)));
        editor.apply();
    }

    public boolean shouldAutoCorrectRewardScreen () {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_auto_correct_rewardscreen),AUTO_CORRECT_REWARDSCREEN);
    }
    public void setAutoCorrectRewardScreen (boolean autoCorrect) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putBoolean(context.getString(R.string.preferences_key_auto_correct_rewardscreen),autoCorrect);
        editor.apply();
    }

    public boolean shouldAutoCorrectMenusScreen () {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_auto_correct_menusscreen),AUTO_CORRECT_MENUSSCREEN);
    }
    public void setAutoCorrectMenusScreen (boolean autoCorrect) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putBoolean(context.getString(R.string.preferences_key_auto_correct_menusscreen),autoCorrect);
        editor.apply();
    }

    public void setPokeballCoords(float x, float y) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        SharedPreferences.Editor editor = sharedPreferences.edit() ;
        editor.putString(context.getString(R.string.preferences_key_pokeball_coords), x+";"+y);
        editor.apply();
    }

    public boolean shouldGiftsEnabled() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_gifts_enabled), GIFTS_ENABLED);
    }
    public void setGiftsEnabled(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_gifts_enabled), enabled).apply();
    }

    public boolean shouldGiftSend() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_gift_send), GIFT_SEND);
    }
    public void setGiftSend(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_gift_send), enabled).apply();
    }

    public boolean shouldGiftOpen() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_gift_open), GIFT_OPEN);
    }
    public void setGiftOpen(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_gift_open), enabled).apply();
    }

    public boolean shouldGiftPinPostcard() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_gift_pin), GIFT_PIN_POSTCARD);
    }
    public void setGiftPinPostcard(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_gift_pin), enabled).apply();
    }

    // Réutilise la clé settings_gift_pin : le switch pilote désormais l'ajout d'un sticker
    // avant l'envoi (au lieu de l'épinglage systématique de la carte postale).
    public boolean shouldGiftAddSticker() {
        return shouldGiftPinPostcard();
    }
    public void setGiftAddSticker(boolean enabled) {
        setGiftPinPostcard(enabled);
    }

    public boolean shouldFriendshipGuard() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_friendship_guard), FRIENDSHIP_GUARD);
    }
    public void setFriendshipGuard(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_friendship_guard), enabled).apply();
    }

    public boolean shouldRocketBattleEnabled() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_rocket_battle_enabled), ROCKET_BATTLE_ENABLED);
    }
    public void setRocketBattleEnabled(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_rocket_battle_enabled), enabled).apply();
    }

    public boolean shouldAutoIncubateEggs() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        return sharedPreferences.getBoolean(context.getString(R.string.preferences_key_auto_incubate_eggs), AUTO_INCUBATE_EGGS);
    }
    public void setAutoIncubateEggs(boolean enabled) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        sharedPreferences.edit().putBoolean(context.getString(R.string.preferences_key_auto_incubate_eggs), enabled).apply();
    }

    public TeamRocketPolicy.ShieldPolicy getShieldPolicy() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        String raw = sharedPreferences.getString(context.getString(R.string.preferences_key_rocket_shield_policy), ROCKET_SHIELD_POLICY);
        try {
            return TeamRocketPolicy.ShieldPolicy.valueOf(raw);
        } catch (IllegalArgumentException | NullPointerException e) {
            return TeamRocketPolicy.ShieldPolicy.ALWAYS;
        }
    }
    public void setShieldPolicy(TeamRocketPolicy.ShieldPolicy policy) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        TeamRocketPolicy.ShieldPolicy safe = policy != null ? policy : TeamRocketPolicy.ShieldPolicy.ALWAYS;
        sharedPreferences.edit().putString(context.getString(R.string.preferences_key_rocket_shield_policy), safe.name()).apply();
    }

    public EncounterPolicy.BallType getBallType() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        String raw = sharedPreferences.getString(context.getString(R.string.preferences_key_ball_type), ENCOUNTER_BALL_TYPE);
        return EncounterPolicy.parseBallType(raw);
    }
    public void setBallType(EncounterPolicy.BallType ballType) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        EncounterPolicy.BallType safe = ballType != null ? ballType : EncounterPolicy.BallType.DEFAULT;
        sharedPreferences.edit().putString(context.getString(R.string.preferences_key_ball_type), safe.name()).apply();
    }

    public EncounterPolicy.BerryType getBerryType() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        String raw = sharedPreferences.getString(context.getString(R.string.preferences_key_berry_type), ENCOUNTER_BERRY_TYPE);
        return EncounterPolicy.parseBerryType(raw);
    }
    public void setBerryType(EncounterPolicy.BerryType berryType) {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);
        EncounterPolicy.BerryType safe = berryType != null ? berryType : EncounterPolicy.BerryType.NONE;
        sharedPreferences.edit().putString(context.getString(R.string.preferences_key_berry_type), safe.name()).apply();
    }

    public float[] getPokeballCoords() {
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(context);

        String coords = sharedPreferences.getString(context.getString(R.string.preferences_key_pokeball_coords), "-1;-1");
        String[] parts = coords.split(";");
        float x = Float.parseFloat(parts[0]);
        float y = Float.parseFloat(parts[1]);
        return new float[]{x, y};
    }

}
