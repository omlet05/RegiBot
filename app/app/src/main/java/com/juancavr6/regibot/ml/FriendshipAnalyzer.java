package com.juancavr6.regibot.ml;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;

/**
 * Deterministic HSV/geometry analyzer for Pokémon GO's Friends list and Friend Profile screens.
 *
 * Used automatically whenever the optional YOLOv8 detector (model_detector_friendship.tflite)
 * is not bundled, so gift sending/opening and the Lucky Egg friendship guard work out of the box.
 */
public class FriendshipAnalyzer {

    public static class HeartAnalysis {
        public final int filledHearts;
        public final float nextHeartFillRatio;
        public final boolean rowDetected;

        public HeartAnalysis(int filledHearts, float nextHeartFillRatio, boolean rowDetected) {
            this.filledHearts = filledHearts;
            this.nextHeartFillRatio = nextHeartFillRatio;
            this.rowDetected = rowDetected;
        }

        /**
         * Conservative Lucky Egg guard: true when the next unfilled heart already shows
         * substantial orange progress (e.g. >= 80%), indicating a level-up is imminent.
         */
        public boolean isNearLevelUp() {
            return rowDetected && filledHearts < 5 && nextHeartFillRatio >= 0.80f;
        }

        @Override
        public String toString() {
            return "HeartAnalysis{filled=" + filledHearts
                    + ", nextRatio=" + nextHeartFillRatio
                    + ", detected=" + rowDetected + "}";
        }
    }

    /**
     * Scans the friends list for the first row displaying a received gift icon
     * (bright magenta bow in the left-center column).
     *
     * @return bounding box around the gift icon, or null if none found.
     */
    public static RectF findAvailableGiftOnFriendsList(Bitmap bitmap) {
        if (bitmap == null) return null;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int xStart = Math.round(w * 0.25f);
        int xEnd = Math.round(w * 0.50f);
        int yStart = Math.round(h * 0.31f);
        int yEnd = Math.round(h * 0.86f);

        int clusterStartY = -1;
        int lastHitY = -1;
        int clusterHits = 0;

        for (int y = yStart; y < yEnd; y += 6) {
            int rowHits = 0;
            for (int x = xStart; x < xEnd; x += 4) {
                int pixel = bitmap.getPixel(x, y);
                Color.colorToHSV(pixel, hsv);
                if (isGiftMagenta(hsv)) {
                    rowHits++;
                }
            }
            if (rowHits >= 5) {
                if (clusterStartY == -1) {
                    clusterStartY = y;
                    clusterHits = 1;
                } else {
                    clusterHits++;
                }
                lastHitY = y;
            } else if (clusterStartY != -1 && (y - lastHitY) > Math.round(h * 0.03f)) {
                if (clusterHits >= 3) {
                    float left = w * 0.29f;
                    float right = w * 0.43f;
                    return new RectF(left, clusterStartY, right, lastHitY);
                }
                clusterStartY = -1;
                clusterHits = 0;
            }
        }

        if (clusterStartY != -1 && clusterHits >= 3) {
            return new RectF(w * 0.29f, clusterStartY, w * 0.43f, lastHitY);
        }
        return null;
    }

    /**
     * Analyzes the 5 friendship hearts on friendProfileScreen.
     *
     * Calibrated on the 2026 friend profile layout (1080x2404):
     *   horizontal range: [0.405 .. 0.735] * width  (5 equal slots)
     *   vertical range:   [0.556 .. 0.592] * height
     */
    public static HeartAnalysis analyzeProfileHearts(Bitmap bitmap) {
        if (bitmap == null) return new HeartAnalysis(0, 0f, false);
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        float rowLeft = w * 0.405f;
        float rowRight = w * 0.735f;
        float slotWidth = (rowRight - rowLeft) / 5f;
        int yStart = Math.round(h * 0.556f);
        int yEnd = Math.round(h * 0.592f);

        int filled = 0;
        float nextRatio = 0f;
        boolean sawFilled = false;

        for (int slot = 0; slot < 5; slot++) {
            int sx0 = Math.round(rowLeft + slot * slotWidth);
            int sx1 = Math.round(rowLeft + (slot + 1) * slotWidth);

            int total = 0;
            int orange = 0;
            for (int y = yStart; y < yEnd; y += 3) {
                for (int x = sx0; x < sx1; x += 3) {
                    int pixel = bitmap.getPixel(x, y);
                    Color.colorToHSV(pixel, hsv);
                    total++;
                    if (isHeartOrange(hsv)) {
                        orange++;
                    }
                }
            }

            float ratio = total > 0 ? (float) orange / total : 0f;
            // A fully filled heart occupies ~45-65% of its rectangular slot (circular badge).
            if (ratio >= 0.42f) {
                filled++;
                sawFilled = true;
            } else {
                // Normalize orange arc fraction against the filled-heart ceiling (~0.45f)
                nextRatio = Math.min(1f, ratio / 0.45f);
                break;
            }
        }

        return new HeartAnalysis(filled, nextRatio, sawFilled || nextRatio > 0.01f);
    }

    /**
     * Checks whether the "CADEAU / GIFT" action button on friendProfileScreen is active
     * (colorful magenta bow or yellow box) rather than greyed out.
     */
    public static boolean isGiftButtonActive(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int xStart = Math.round(w * 0.10f);
        int xEnd = Math.round(w * 0.28f);
        int yStart = Math.round(h * 0.65f);
        int yEnd = Math.round(h * 0.715f);

        int hits = 0;
        for (int y = yStart; y < yEnd; y += 3) {
            for (int x = xStart; x < xEnd; x += 3) {
                int pixel = bitmap.getPixel(x, y);
                Color.colorToHSV(pixel, hsv);
                if (isGiftColor(hsv)) {
                    hits++;
                    if (hits >= 40) return true;
                }
            }
        }
        return false;
    }

    /** Returns the tap target rectangle for the gift button on friendProfileScreen. */
    public static RectF giftButtonRect(int width, int height) {
        return new RectF(width * 0.12f, height * 0.655f, width * 0.26f, height * 0.715f);
    }

    /**
     * Detects the full-screen gift postcard screen ("ENVOYER / SEND" or "OUVRIR / OPEN").
     * Verified on Pixel 10 Pro XL (1080x2404):
     *   - postcard screen: top_bow ~1989, pill_green ~2113
     *   - friends list:    top_bow 0,     pill_green 0
     *   - friend profile:  top_bow 26,    pill_green 0
     */
    public static boolean isGiftSendOrOpenScreen(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int bowHits = 0;
        for (int y = Math.round(h * 0.12f); y < Math.round(h * 0.28f); y += 6) {
            for (int x = Math.round(w * 0.35f); x < Math.round(w * 0.72f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[0] >= 305f && hsv[0] <= 355f && hsv[1] >= 0.45f && hsv[2] >= 0.50f) {
                    bowHits++;
                }
            }
        }
        if (bowHits < 250) return false;

        int pillHits = 0;
        for (int y = Math.round(h * 0.83f); y < Math.round(h * 0.885f); y += 4) {
            for (int x = Math.round(w * 0.22f); x < Math.round(w * 0.78f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[0] >= 70f && hsv[0] <= 170f && hsv[1] >= 0.25f && hsv[2] >= 0.45f) {
                    pillHits++;
                }
            }
        }
        return pillHits >= 300;
    }

    /** Returns the tap target rectangle for the bottom green ENVOYER / OUVRIR pill button. */
    public static RectF giftActionPillRect(int width, int height) {
        return new RectF(width * 0.25f, height * 0.835f, width * 0.75f, height * 0.880f);
    }

    /** Returns the tap target rectangle for the postcard Pin icon next to ENVOYER / OUVRIR. */
    public static RectF giftPinButtonRect(int width, int height) {
        return new RectF(width * 0.855f, height * 0.832f, width * 0.945f, height * 0.882f);
    }

    /** Returns the X close button position directly beneath ENVOYER / OUVRIR (for fast animation skip). */
    public static RectF giftCloseXRect(int width, int height) {
        return new RectF(width * 0.45f, height * 0.922f, width * 0.55f, height * 0.960f);
    }

    /** Bouton "AJOUTER UN STICKER" / "CHANGER DE STICKER" (contour vert au-dessus de ENVOYER). */
    public static RectF giftStickerButtonRect(int width, int height) {
        return new RectF(width * 0.11f, height * 0.745f, width * 0.89f, height * 0.810f);
    }

    /** Onglet "RÉCENTS" / "RECENTS" dans la grille de stickers ( stickers possédés ). */
    public static RectF giftStickerRecentsTabRect(int width, int height) {
        return new RectF(width * 0.24f, height * 0.525f, width * 0.37f, height * 0.565f);
    }

    /** Premier sticker de la grille "REÇUS RÉCEMMENT" (le plus à gauche, possédé). */
    public static RectF giftStickerFirstRect(int width, int height) {
        return new RectF(width * 0.06f, height * 0.615f, width * 0.22f, height * 0.700f);
    }

    /** X de fermeture de la grille de stickers (en bas au centre). */
    public static RectF giftStickerGridCloseRect(int width, int height) {
        return new RectF(width * 0.45f, height * 0.945f, width * 0.55f, height * 0.985f);
    }

    /**
     * Trouve le premier sticker POSSÉDÉ dans la grille (coloré), en ignorant les "x0"
     * (grisés/désaturés). Scanne la grille 4 colonnes x 2 lignes et compare la saturation
     * moyenne de chaque case : un sticker possédé est coloré, un x0 est gris.
     * Retourne null si aucun sticker possédé n'est visible.
     */
    public static RectF findOwnedStickerRect(Bitmap bitmap) {
        if (bitmap == null) return null;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] colX = {0.139f, 0.370f, 0.602f, 0.833f};
        float[] rowY = {0.657f, 0.811f};
        float[] hsv = new float[3];

        for (float ry : rowY) {
            for (float cx : colX) {
                int x0 = Math.max(0, Math.round((cx - 0.055f) * w));
                int x1 = Math.min(w - 1, Math.round((cx + 0.055f) * w));
                int y0 = Math.max(0, Math.round((ry - 0.045f) * h));
                int y1 = Math.min(h - 1, Math.round((ry + 0.045f) * h));

                double satSum = 0;
                int samples = 0;
                for (int y = y0; y < y1; y += 8) {
                    for (int x = x0; x < x1; x += 8) {
                        Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                        satSum += hsv[1];
                        samples++;
                    }
                }
                if (samples == 0) continue;
                double avgSat = satSum / samples;
                // Sticker possédé = coloré (sat élevée) ; x0 = grisé (sat faible)
                if (avgSat >= 0.30) {
                    return new RectF((cx - 0.055f) * w, (ry - 0.045f) * h,
                            (cx + 0.055f) * w, (ry + 0.045f) * h);
                }
            }
        }
        return null;
    }

    private static boolean isGiftMagenta(float[] hsv) {
        float hue = hsv[0];
        return hue >= 305f && hue <= 355f && hsv[1] >= 0.55f && hsv[2] >= 0.55f;
    }

    private static boolean isGiftColor(float[] hsv) {
        float hue = hsv[0];
        boolean isMagenta = hue >= 305f && hue <= 355f;
        boolean isYellow = hue >= 35f && hue <= 60f;
        return (isMagenta || isYellow) && hsv[1] >= 0.45f && hsv[2] >= 0.55f;
    }

    private static boolean isHeartOrange(float[] hsv) {
        float hue = hsv[0];
        return hue >= 5f && hue <= 30f && hsv[1] >= 0.45f && hsv[2] >= 0.60f;
    }
}
