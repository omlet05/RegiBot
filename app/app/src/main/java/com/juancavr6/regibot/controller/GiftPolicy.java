package com.juancavr6.regibot.controller;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Règles des cadeaux et de l'amitié dans Pokémon GO (vérifiées déc. 2026) :
 *
 * - Paliers d'amitié (XP cumulés) : 3 000 / 10 000 / 50 000 / 100 000 / 150 000 XP.
 * - 1 interaction par ami et par jour (envoi OU ouverture d'un cadeau ; l'envoi ne rapporte
 *   de l'XP que quand l'ami ouvre le cadeau).
 * - Limites quotidiennes : 100 cadeaux envoyés max, 30 cadeaux ouverts max, 1 cadeau/ami/jour.
 * - Un œuf chance double l'XP du palier franchi : pour garder le contrôle manuel (œuf chance),
 *   on bloque toute interaction qui ferait franchir un palier d'amitié.
 */
public class GiftPolicy {

    /** Seuils XP des paliers d'amitié (index 0 = Bon ami ... 4 = Forever). */
    public static final int[] FRIENDSHIP_XP_THRESHOLDS = {3000, 10000, 50000, 100000, 150000};

    /** XP gagnées par interaction cadeau (1 interaction/jour/ami). */
    public static final int XP_PER_GIFT_INTERACTION = 3000;

    public static final int MAX_GIFTS_SENT_PER_DAY = 100;
    public static final int MAX_GIFTS_OPENED_PER_DAY = 30;

    private static final String KEY_GIFT_DAY = "gift_day";
    private static final String KEY_GIFT_SENT = "gift_sent_today";
    private static final String KEY_GIFT_OPENED = "gift_opened_today";

    /** Niveau d'amitié actuel à partir de l'XP cumulée (0 = simple ami, 1..5 = paliers). */
    public static int friendshipLevel(int xp) {
        int level = 0;
        for (int threshold : FRIENDSHIP_XP_THRESHOLDS) {
            if (xp >= threshold) level++;
        }
        return level;
    }

    /** Seuil XP du prochain palier, ou -1 si palier max atteint. */
    public static int nextLevelThreshold(int xp) {
        for (int threshold : FRIENDSHIP_XP_THRESHOLDS) {
            if (xp < threshold) return threshold;
        }
        return -1;
    }

    /**
     * true si une interaction cadeau ferait franchir un palier d'amitié.
     * Dans ce cas, ne PAS interagir : garder le palier pour un œuf chance manuel.
     */
    public static boolean wouldLevelUp(int currentXp, int xpGain) {
        int next = nextLevelThreshold(currentXp);
        return next > 0 && currentXp + xpGain >= next;
    }

    // --- Compteurs journaliers (persistés) ---

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    private static void resetIfNewDay(Context context) {
        SharedPreferences p = prefs(context);
        String storedDay = p.getString(KEY_GIFT_DAY, "");
        if (!today().equals(storedDay)) {
            p.edit()
                    .putString(KEY_GIFT_DAY, today())
                    .putInt(KEY_GIFT_SENT, 0)
                    .putInt(KEY_GIFT_OPENED, 0)
                    .apply();
        }
    }

    public static int giftsSentToday(Context context) {
        resetIfNewDay(context);
        return prefs(context).getInt(KEY_GIFT_SENT, 0);
    }

    public static int giftsOpenedToday(Context context) {
        resetIfNewDay(context);
        return prefs(context).getInt(KEY_GIFT_OPENED, 0);
    }

    public static boolean canSendGift(Context context) {
        return giftsSentToday(context) < MAX_GIFTS_SENT_PER_DAY;
    }

    public static boolean canOpenGift(Context context) {
        return giftsOpenedToday(context) < MAX_GIFTS_OPENED_PER_DAY;
    }

    public static void registerGiftSent(Context context) {
        resetIfNewDay(context);
        SharedPreferences p = prefs(context);
        p.edit().putInt(KEY_GIFT_SENT, p.getInt(KEY_GIFT_SENT, 0) + 1).apply();
    }

    public static void registerGiftOpened(Context context) {
        resetIfNewDay(context);
        SharedPreferences p = prefs(context);
        p.edit().putInt(KEY_GIFT_OPENED, p.getInt(KEY_GIFT_OPENED, 0) + 1).apply();
    }
}
