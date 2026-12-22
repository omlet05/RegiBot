package com.juancavr6.regibot.ml;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Deterministic HSV & gesture helpers for Team GO Rocket battles.
 *
 * Works with zero extra native dependencies (16 KB page-size safe on Android 15-17).
 * Optional OCR taunt reading can be layered via Play Services ML Kit Text Recognition.
 */
public class RocketAnalyzer {

    /** Minimum detector confidence for rocket_pokestop when validated by HSV dark-cube + red-R check. */
    public static final float ROCKET_POKESTOP_MIN_SCORE = 0.05f;

    /** Safe upper-center arena zone for Fast Attack taps (clear of Charged Attacks & Shield button). */
    public static RectF fastAttackTapRect(int width, int height) {
        return new RectF(width * 0.44f, height * 0.40f, width * 0.56f, height * 0.49f);
    }

    /** Protect Shield pink hexagon button measured live on rocket_shield_01.png: (0.50w, 0.845h). */
    public static RectF shieldButtonRect(int width, int height) {
        return new RectF(width * 0.38f, height * 0.79f, width * 0.62f, height * 0.90f);
    }

    /** Charged Attack button inner disc measured live on 1080x2404: slot 0=(0.30w, 0.892h), slot 1=(0.70w, 0.892h). */
    public static RectF chargedButtonRect(int width, int height, boolean dualMove, int slot) {
        float cx = dualMove ? (slot == 0 ? 0.30f : 0.70f) : 0.50f;
        float cy = 0.892f;
        float rx = 0.06f;
        float ry = 0.028f;
        return new RectF((cx - rx) * width, (cy - ry) * height, (cx + rx) * width, (cy + ry) * height);
    }

    /** Switch Pokémon button (opens 2-slot bench drawer). */
    public static RectF switchButtonRect(int width, int height) {
        return new RectF(width * 0.83f, height * 0.60f, width * 0.94f, height * 0.66f);
    }

    /** Second Pokémon slot inside the open switch drawer. */
    public static RectF switchSlot2Rect(int width, int height) {
        return new RectF(width * 0.78f, height * 0.43f, width * 0.92f, height * 0.50f);
    }

    /** "UTILISER CETTE ÉQUIPE / USE THIS PARTY" button measured live on rocket_party_01.png (0.50w, 0.867h). */
    public static RectF usePartyButtonRect(int width, int height) {
        return new RectF(width * 0.25f, height * 0.84f, width * 0.75f, height * 0.895f);
    }

    /** "COMBAT / BATTLE" button measured live on rocket_live_02.png (0.50w, 0.724h). */
    public static RectF dialogueCombatButtonRect(int width, int height) {
        return new RectF(width * 0.24f, height * 0.695f, width * 0.76f, height * 0.752f);
    }

    /** "SAUVER LE POKÉMON / RESCUE POKÉMON" button measured live on rocket_reward_01.png (0.50w, 0.704h). */
    public static RectF rescuePokemonButtonRect(int width, int height) {
        return new RectF(width * 0.15f, height * 0.675f, width * 0.85f, height * 0.735f);
    }

    /**
     * Returns the tap rectangle for one of the 3 Pokémon slots on rocketPartyScreen
     * (measured on rocket_party_01.png: slots centered at x=0.21w, 0.50w, 0.79w, y=0.72h).
     */
    public static RectF partySlotRect(int width, int height, int slotIndex) {
        float cx = slotIndex == 0 ? 0.21f : (slotIndex == 1 ? 0.50f : 0.79f);
        float cy = 0.72f;
        return new RectF((cx - 0.10f) * width, (cy - 0.045f) * height, (cx + 0.10f) * width, (cy + 0.045f) * height);
    }

    /**
     * Returns the tap rectangle for row 1 (top highest-CP Pokémon results) in the 3-column
     * Pokémon picker grid so slots 0/1/2 pick distinct counters (left/center/right).
     */
    public static RectF pickerResultSlotRect(int width, int height, int slotIndex) {
        int clamped = Math.max(0, Math.min(2, slotIndex));
        float cx = clamped == 0 ? 0.18f : (clamped == 1 ? 0.50f : 0.82f);
        float cy = 0.34f;
        return new RectF((cx - 0.10f) * width, (cy - 0.055f) * height, (cx + 0.10f) * width, (cy + 0.055f) * height);
    }

    /** Builds a horizontal swipe path to cycle to the next saved Battle Party on rocketPartyScreen. */
    public static Path buildNextPartySwipePath(int width, int height) {
        Path p = new Path();
        p.moveTo(width * 0.82f, height * 0.70f);
        p.lineTo(width * 0.18f, height * 0.70f);
        return p;
    }

    /** Builds a reverse horizontal swipe path to return to the previous saved Battle Party. */
    public static Path buildPrevPartySwipePath(int width, int height) {
        Path p = new Path();
        p.moveTo(width * 0.18f, height * 0.70f);
        p.lineTo(width * 0.82f, height * 0.70f);
        return p;
    }

    /**
     * Pure HSV check for dark/black Team GO Rocket PokéStop cube/base/disc pixels (Twilight-tolerant).
     */
    public static boolean isRocketDarkPixel(float h, float s, float v) {
        return v <= 0.28f && s <= 0.65f;
    }

    /**
     * Pure HSV check for bright red/orange Team GO Rocket "R" accent pixels (Twilight-tolerant).
     */
    public static boolean isRocketRedAccentPixel(float h, float s, float v) {
        return (h <= 28f || h >= 340f) && s >= 0.60f && v >= 0.45f;
    }

    /**
     * Conservative color-count validation for a low-confidence ML rocket_pokestop detection box.
     */
    public static boolean isRocketStopColorMatch(int darkHits, int redHits, int totalSamples) {
        if (totalSamples <= 0) return false;
        float darkRatio = (float) darkHits / totalSamples;
        return darkHits >= 6 && darkRatio >= 0.06f && redHits >= 3;
    }

    /**
     * Validates a low-confidence rocket_pokestop detection box by checking for a dark/black
     * cube/disc and bright red/orange "R" accent around the box (Twilight-tolerant).
     */
    public static boolean isRocketStopCandidate(Bitmap bitmap, RectF box) {
        if (bitmap == null || box == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w <= 0 || h <= 0) return false;

        float padX = Math.max(12f, box.width() * 0.35f);
        float padTop = Math.max(18f, box.height() * 0.60f);
        float padBottom = Math.max(10f, box.height() * 0.20f);
        int x0 = Math.max(0, Math.round(box.left - padX));
        int x1 = Math.min(w - 1, Math.round(box.right + padX));
        int y0 = Math.max(0, Math.round(box.top - padTop));
        int y1 = Math.min(h - 1, Math.round(box.bottom + padBottom));
        if (x1 <= x0 || y1 <= y0) return false;

        int stepX = Math.max(2, (x1 - x0) / 18);
        int stepY = Math.max(2, (y1 - y0) / 22);
        float[] hsv = new float[3];
        int darkHits = 0;
        int redHits = 0;
        int total = 0;

        for (int y = y0; y <= y1; y += stepY) {
            for (int x = x0; x <= x1; x += stepX) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                total++;
                if (isRocketDarkPixel(hsv[0], hsv[1], hsv[2])) {
                    darkHits++;
                } else if (isRocketRedAccentPixel(hsv[0], hsv[1], hsv[2])) {
                    redHits++;
                }
            }
        }
        return isRocketStopColorMatch(darkHits, redHits, total);
    }

    /**
     * Conservative Twilight-tolerant HSV fallback scan for a Team GO Rocket PokéStop on the map
     * (dark/black cube/disc with a bright red/orange "R" accent). Returns null if no strong candidate exists.
     */
    public static RectF findRocketPokestopOnMap(Bitmap bitmap, int width, int height) {
        if (bitmap == null || width <= 0 || height <= 0) return null;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int cellW = Math.max(24, Math.round(w * 0.10f));
        int cellH = Math.max(24, Math.round(h * 0.075f));
        int strideX = Math.max(12, cellW / 2);
        int strideY = Math.max(12, cellH / 2);
        int stepX = Math.max(4, cellW / 12);
        int stepY = Math.max(4, cellH / 12);

        int minX = Math.round(w * 0.06f);
        int maxX = Math.round(w * 0.94f) - cellW;
        int minY = Math.round(h * 0.18f);
        int maxY = Math.round(h * 0.78f) - cellH;

        float[] hsv = new float[3];
        RectF bestRect = null;
        int bestScore = 0;

        for (int y0 = minY; y0 <= maxY; y0 += strideY) {
            for (int x0 = minX; x0 <= maxX; x0 += strideX) {
                float cx = x0 + cellW * 0.5f;
                float cy = y0 + cellH * 0.5f;
                // Skip player avatar zone at map center
                if (cx > w * 0.43f && cx < w * 0.57f && cy > h * 0.58f && cy < h * 0.68f) {
                    continue;
                }

                int darkHits = 0;
                int redHits = 0;
                int total = 0;
                for (int y = y0; y < y0 + cellH; y += stepY) {
                    for (int x = x0; x < x0 + cellW; x += stepX) {
                        Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                        total++;
                        if (isRocketDarkPixel(hsv[0], hsv[1], hsv[2])) {
                            darkHits++;
                        } else if (isRocketRedAccentPixel(hsv[0], hsv[1], hsv[2])) {
                            redHits++;
                        }
                    }
                }
                if (total == 0) continue;
                float darkRatio = (float) darkHits / total;
                float redRatio = (float) redHits / total;
                if (darkHits >= 14 && darkRatio >= 0.14f && redHits >= 6 && redRatio <= 0.45f) {
                    int score = darkHits + (redHits * 2);
                    if (score > bestScore) {
                        bestScore = score;
                        float scaleX = (float) width / w;
                        float scaleY = (float) height / h;
                        bestRect = new RectF(
                                x0 * scaleX,
                                y0 * scaleY,
                                (x0 + cellW) * scaleX,
                                (y0 + cellH) * scaleY
                        );
                    }
                }
            }
        }
        return bestRect;
    }

    /**
     * Checks whether the green "COMBAT / BATTLE" pill button is visible on the Rocket dialogue screen 2
     * (measured live on rocket_live_02.png at [0.24w..0.76w, 0.695h..0.752h]).
     */
    public static boolean hasDialogueCombatButton(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];
        int pillHits = 0;
        for (int y = Math.round(h * 0.695f); y < Math.round(h * 0.752f); y += 4) {
            for (int x = Math.round(w * 0.24f); x < Math.round(w * 0.76f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[0] >= 70f && hsv[0] <= 170f && hsv[1] >= 0.25f && hsv[2] >= 0.45f) {
                    pillHits++;
                }
            }
        }
        return pillHits >= 700;
    }

    /**
     * Detects the Team GO Rocket victory summary card ("RÉSUMÉ" + green "SAUVER LE POKÉMON" pill).
     * Verified on Pixel 10 Pro XL (1080x2404):
     *   - rocket_reward_01.png / debug_2010.png: rescue_pill=2965, pale_card=3729
     *   - friends / party / map / encounter: rescue_pill=0
     */
    public static boolean isRocketRewardScreen(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int pillHits = 0;
        for (int y = Math.round(h * 0.675f); y < Math.round(h * 0.735f); y += 4) {
            for (int x = Math.round(w * 0.18f); x < Math.round(w * 0.82f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[0] >= 70f && hsv[0] <= 170f && hsv[1] >= 0.25f && hsv[2] >= 0.45f) {
                    pillHits++;
                }
            }
        }
        if (pillHits < 800) return false;

        int cardHits = 0;
        for (int y = Math.round(h * 0.30f); y < Math.round(h * 0.60f); y += 12) {
            for (int x = Math.round(w * 0.15f); x < Math.round(w * 0.85f); x += 12) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[2] >= 0.65f && hsv[1] <= 0.32f) {
                    cardHits++;
                }
            }
        }
        return cardHits >= 1500;
    }

    /**
     * Detects the Team GO Rocket party selection screen ("CHOISIS TON ÉQUIPE" + green
     * "UTILISER CETTE ÉQUIPE" pill at 0.867h) while excluding gift postcard screens (top bow).
     * Verified on Pixel 10 Pro XL (1080x2404):
     *   - rocket_party_01.png: pill=2138, card=2819, bow=0
     *   - gift_stuck.png:      pill=1837, card=3357, bow=1989 (excluded)
     *   - friends/battle/map/encounter: pill=0
     */
    public static boolean isRocketPartyScreen(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int pillHits = 0;
        for (int y = Math.round(h * 0.84f); y < Math.round(h * 0.895f); y += 4) {
            for (int x = Math.round(w * 0.22f); x < Math.round(w * 0.78f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[0] >= 70f && hsv[0] <= 170f && hsv[1] >= 0.25f && hsv[2] >= 0.45f) {
                    pillHits++;
                }
            }
        }
        if (pillHits < 800) return false;

        int bowHits = 0;
        for (int y = Math.round(h * 0.12f); y < Math.round(h * 0.28f); y += 6) {
            for (int x = Math.round(w * 0.35f); x < Math.round(w * 0.72f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[0] >= 305f && hsv[0] <= 355f && hsv[1] >= 0.45f && hsv[2] >= 0.50f) {
                    bowHits++;
                }
            }
        }
        if (bowHits >= 100) return false;

        int cardHits = 0;
        for (int y = Math.round(h * 0.55f); y < Math.round(h * 0.80f); y += 12) {
            for (int x = Math.round(w * 0.12f); x < Math.round(w * 0.88f); x += 12) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[2] >= 0.65f && hsv[1] <= 0.35f) {
                    cardHits++;
                }
            }
        }
        return cardHits >= 1200;
    }

    /**
     * Detects the Team GO Rocket Grunt pre-battle dialogue screen via the bright red "R" logo
     * on the chest ([0.30w..0.62w, 0.36h..0.52h]) AND the dark translucent bottom banner.
     * Verified on Pixel 10 Pro XL (1080x2404):
     *   - rocket_intro_01.png: red_R=1223, dark_banner=1486
     *   - map/friends/encounter/pokestop: red_R=0..10
     */
    public static boolean isRocketDialogueScreen(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int redHits = 0;
        // Wide x range [0.30..0.78] covers both male Grunt (center-left R) and female Grunt (center-right R).
        for (int y = Math.round(h * 0.35f); y < Math.round(h * 0.53f); y += 6) {
            for (int x = Math.round(w * 0.30f); x < Math.round(w * 0.78f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if ((hsv[0] <= 22f || hsv[0] >= 345f) && hsv[1] >= 0.65f && hsv[2] >= 0.55f) {
                    redHits++;
                }
            }
        }
        if (redHits < 350) return false;

        int darkHits = 0;
        for (int y = Math.round(h * 0.86f); y < Math.round(h * 0.95f); y += 8) {
            for (int x = Math.round(w * 0.08f); x < Math.round(w * 0.92f); x += 16) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[2] <= 0.30f) {
                    darkHits++;
                }
            }
        }
        return darkHits >= 600 || hasDialogueCombatButton(bitmap);
    }

    /**
     * Checks if a Charged Attack circle appears fully charged.
     * Calibrated live on rocket_battle_hud2.png (including low-saturation Rock/Steel/Normal moves
     * under Twilight tint):
     *   - ready Éboulement (0.30w): highV(V>=0.58) = 0.96
     *   - empty center     (0.50w): highV(V>=0.58) = 0.07
     *   - uncharged slot 1 (0.70w): highV(V>=0.58) = 0.12
     * Requires both the top half and overall inner disc to be bright, preventing partial-charge
     * triggers (whose top half remains dark).
     */
    public static boolean isChargedMoveReady(Bitmap bitmap, boolean dualMove, int slot) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        RectF rect = chargedButtonRect(w, h, dualMove, slot);
        float midY = rect.centerY();
        float[] hsv = new float[3];

        int total = 0;
        int bright = 0;
        int topTotal = 0;
        int topBright = 0;
        int stepX = Math.max(2, Math.round(rect.width() / 10f));
        int stepY = Math.max(2, Math.round(rect.height() / 10f));
        for (int y = Math.round(rect.top); y <= Math.round(rect.bottom); y += stepY) {
            for (int x = Math.round(rect.left); x <= Math.round(rect.right); x += stepX) {
                if (x < 0 || x >= w || y < 0 || y >= h) continue;
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                total++;
                boolean isBright = hsv[2] >= 0.58f;
                if (isBright) bright++;
                if (y <= midY) {
                    topTotal++;
                    if (isBright) topBright++;
                }
            }
        }
        boolean discReady = total > 0 && topTotal > 0
                && ((float) bright / total) >= 0.65f
                && ((float) topBright / topTotal) >= 0.55f;
        if (!discReady) return false;

        // Verify bright white move-name label right below the button (y=[0.938h..0.960h]).
        // Eliminates false positives from bright Pokémon bodies (e.g. Mewtwo's leg at 0.30w has 0 label pixels,
        // while a ready Charged Move like ÉBOULEMENT has ~369 bright white text pixels).
        float cx = dualMove ? (slot == 0 ? 0.30f : 0.70f) : 0.50f;
        int lx0 = Math.max(0, Math.round((cx - 0.08f) * w));
        int lx1 = Math.min(w - 1, Math.round((cx + 0.08f) * w));
        int ly0 = Math.max(0, Math.round(0.938f * h));
        int ly1 = Math.min(h - 1, Math.round(0.960f * h));
        int labelHits = 0;
        for (int y = ly0; y <= ly1; y += 2) {
            for (int x = lx0; x <= lx1; x += 2) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                if (hsv[2] >= 0.60f && hsv[1] <= 0.32f) {
                    labelHits++;
                    if (labelHits >= 40) return true;
                }
            }
        }
        return false;
    }

    /**
     * Scans both dual-move slots (0.30w, 0.70w) and the single-move center slot (0.50w)
     * and returns the tap RectF of the first fully-charged move, or null if none is ready.
     */
    public static RectF findReadyChargedMoveRect(Bitmap bitmap) {
        if (bitmap == null) return null;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (isChargedMoveReady(bitmap, true, 0)) {
            return chargedButtonRect(w, h, true, 0);
        }
        if (isChargedMoveReady(bitmap, true, 1)) {
            return chargedButtonRect(w, h, true, 1);
        }
        if (isChargedMoveReady(bitmap, false, 0)) {
            return chargedButtonRect(w, h, false, 0);
        }
        return null;
    }

    /**
     * Checks if the Protect Shield prompt is visible via the bright pink hexagon shield at
     * [0.38w..0.62w, 0.785h..0.900h] framed by the dark translucent panel on both sides.
     * Calibrated live on rocket_shield_01.png (1080x2404 under Twilight):
     *   - rocket_shield_01.png: pink=0.52, darkPanel=0.72
     *   - normal battle frames: pink=0.00..0.03
     *   - VS intro screen:      pink=0.21, darkPanel=0.52
     */
    public static boolean isShieldPromptVisible(Bitmap bitmap) {
        if (bitmap == null) return false;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float[] hsv = new float[3];

        int pink = 0;
        int tot = 0;
        for (int y = Math.round(h * 0.785f); y < Math.round(h * 0.900f); y += 6) {
            for (int x = Math.round(w * 0.38f); x < Math.round(w * 0.62f); x += 6) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                tot++;
                if ((hsv[0] >= 285f || hsv[0] <= 15f) && hsv[1] >= 0.25f && hsv[2] >= 0.65f) {
                    pink++;
                }
            }
        }
        if (tot == 0 || ((float) pink / tot) < 0.36f) return false;

        int dark = 0;
        int dtot = 0;
        int y0 = Math.round(h * 0.78f);
        int y1 = Math.round(h * 0.92f);
        int lx0 = Math.round(w * 0.06f), lx1 = Math.round(w * 0.25f);
        int rx0 = Math.round(w * 0.75f), rx1 = Math.round(w * 0.94f);
        for (int y = y0; y < y1; y += 8) {
            for (int x = lx0; x < lx1; x += 8) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                dtot++;
                if (hsv[2] <= 0.35f) dark++;
            }
            for (int x = rx0; x < rx1; x += 8) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv);
                dtot++;
                if (hsv[2] <= 0.35f) dark++;
            }
        }
        return dtot > 0 && ((float) dark / dtot) >= 0.60f;
    }

    /**
     * Universal high-coverage continuous sweep path for the Charged Attack bubble mini-game.
     * Covers overlapping horizontal/diagonal passes + center loop across [0.15w..0.85w] x [0.35h..0.72h].
     */
    public static Path buildUniversalChargedSweepPath(int w, int h) {
        Path path = new Path();
        float xL = w * 0.16f;
        float xR = w * 0.84f;
        float xC = w * 0.50f;
        float yT = h * 0.37f;
        float yM = h * 0.54f;
        float yB = h * 0.70f;

        path.moveTo(xC, yM);
        path.lineTo(xL, yM);
        path.lineTo(xR, yM);
        path.lineTo(xL, yT);
        path.lineTo(xR, yB);
        path.lineTo(xL, yB);
        path.lineTo(xR, yT);
        path.lineTo(xC, yT);
        path.lineTo(xC, yB);
        path.lineTo(xL, yM);
        path.lineTo(xC, yT);
        path.lineTo(xR, yM);
        path.lineTo(xC, yB);
        path.lineTo(xL, yM);
        return path;
    }
}
