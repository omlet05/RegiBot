package com.juancavr6.regibot.ml;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Looper;
import android.util.Log;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.juancavr6.regibot.controller.TeamRocketPolicy;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Synchronous Play Services ML Kit OCR helper for Team GO Rocket pre-battle dialogue taunts.
 * Must be called from a background thread (e.g. ActionLooper).
 */
public final class RocketOcrHelper {

    private static final String TAG = "RocketOcrHelper";
    private static volatile TextRecognizer recognizer;

    public static final class OcrResult {
        public final String rawText;
        public final String normalizedText;
        public final TeamRocketPolicy.RocketOpponentType opponentType;

        public OcrResult(String rawText, String normalizedText, TeamRocketPolicy.RocketOpponentType opponentType) {
            this.rawText = rawText;
            this.normalizedText = normalizedText;
            this.opponentType = opponentType;
        }
    }

    private RocketOcrHelper() {}

    private static TextRecognizer getRecognizer() {
        TextRecognizer local = recognizer;
        if (local == null) {
            synchronized (RocketOcrHelper.class) {
                local = recognizer;
                if (local == null) {
                    local = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                    recognizer = local;
                }
            }
        }
        return local;
    }

    /**
     * Crops a normalized sub-region [leftPct..rightPct, topPct..bottomPct] of the screenshot
     * and runs Play Services ML Kit OCR synchronously. Must be called off the main thread.
     */
    public static String recognizeRegion(Bitmap screenshot,
                                         float leftPct, float topPct,
                                         float rightPct, float bottomPct,
                                         long timeoutMs) {
        if (screenshot == null || screenshot.isRecycled()) {
            return "";
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.w(TAG, "recognizeRegion() called on main thread; skipping synchronous Tasks.await");
            return "";
        }

        int w = screenshot.getWidth();
        int h = screenshot.getHeight();
        int left = Math.max(0, Math.round(w * leftPct));
        int top = Math.max(0, Math.round(h * topPct));
        int right = Math.min(w, Math.round(w * rightPct));
        int bottom = Math.min(h, Math.round(h * bottomPct));
        int cropW = right - left;
        int cropH = bottom - top;
        if (cropW < 32 || cropH < 32) {
            return "";
        }

        Bitmap cropped = Bitmap.createBitmap(screenshot, left, top, cropW, cropH);
        Task<Text> task = null;
        try {
            InputImage image = InputImage.fromBitmap(cropped, 0);
            task = getRecognizer().process(image);
            Text result = Tasks.await(task, timeoutMs, TimeUnit.MILLISECONDS);
            return result != null && result.getText() != null ? result.getText().trim() : "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "OCR interrupted", e);
        } catch (TimeoutException e) {
            Log.w(TAG, "OCR timed out after " + timeoutMs + "ms");
        } catch (ExecutionException | RuntimeException e) {
            Log.w(TAG, "OCR failed", e);
        } finally {
            if (task != null && task.isComplete() && !cropped.isRecycled()) {
                cropped.recycle();
            }
        }
        return "";
    }

    /** Predicate interface for locating a matching OCR text line inside a screen region. */
    public interface LineMatcher {
        boolean matches(String lineText);
    }

    /**
     * Runs ML Kit OCR on the given normalized region and returns the full-screen RectF
     * of the first Text.Line (or Text.TextBlock) accepted by {@code matcher}, or null if none.
     */
    public static RectF findMatchingTextRect(Bitmap screenshot,
                                             float leftPct, float topPct,
                                             float rightPct, float bottomPct,
                                             LineMatcher matcher,
                                             long timeoutMs) {
        if (screenshot == null || screenshot.isRecycled() || matcher == null) {
            return null;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.w(TAG, "findMatchingTextRect() called on main thread; skipping");
            return null;
        }

        int w = screenshot.getWidth();
        int h = screenshot.getHeight();
        int left = Math.max(0, Math.round(w * leftPct));
        int top = Math.max(0, Math.round(h * topPct));
        int right = Math.min(w, Math.round(w * rightPct));
        int bottom = Math.min(h, Math.round(h * bottomPct));
        int cropW = right - left;
        int cropH = bottom - top;
        if (cropW < 32 || cropH < 32) return null;

        Bitmap cropped = Bitmap.createBitmap(screenshot, left, top, cropW, cropH);
        Task<Text> task = null;
        try {
            InputImage image = InputImage.fromBitmap(cropped, 0);
            task = getRecognizer().process(image);
            Text result = Tasks.await(task, timeoutMs, TimeUnit.MILLISECONDS);
            if (result == null) return null;
            for (Text.TextBlock block : result.getTextBlocks()) {
                // Tester le bloc complet EN PREMIER (gère les libellés sur 2 lignes : "Baie Framby\ndorée").
                String blockTxt = block.getText();
                if (matcher.matches(blockTxt) && block.getBoundingBox() != null) {
                    Rect b = block.getBoundingBox();
                    return new RectF(left + b.left, top + b.top, left + b.right, top + b.bottom);
                }
                // Si le bloc complet contient déjà un modificateur (dorée/argentée/master), ne jamais
                // retester ses lignes isolées (empêche "Baie Framby" seul de matcher "Baie Framby dorée").
                String blockNorm = TeamRocketPolicy.normalizeOcrText(blockTxt);
                if (blockNorm.contains("dore") || blockNorm.contains("gold")
                        || blockNorm.contains("argent") || blockNorm.contains("silver")
                        || blockNorm.contains("master")) {
                    continue;
                }
                for (Text.Line line : block.getLines()) {
                    String txt = line.getText();
                    if (matcher.matches(txt) && line.getBoundingBox() != null) {
                        Rect b = line.getBoundingBox();
                        return new RectF(left + b.left, top + b.top, left + b.right, top + b.bottom);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "OCR line search interrupted", e);
        } catch (TimeoutException e) {
            Log.w(TAG, "OCR line search timed out after " + timeoutMs + "ms");
        } catch (ExecutionException | RuntimeException e) {
            Log.w(TAG, "OCR line search failed", e);
        } finally {
            if (task != null && task.isComplete() && !cropped.isRecycled()) {
                cropped.recycle();
            }
        }
        return null;
    }

    /**
     * Crops the Grunt/Leader dialogue box ([0.03w..0.97w, 0.56h..0.97h]), runs OCR synchronously
     * with the given timeout, and feeds TeamRocketPolicy.matchTaunt().
     */
    public static OcrResult recognizeTaunt(Bitmap screenshot, long timeoutMs) {
        // Measured live on Pixel 10 Pro XL (1080x2404):
        //   - screen 1 (intro banner): y=[0.85h..0.97h]
        //   - screen 2 (taunt + COMBAT button): y=[0.56h..0.68h]
        String raw = recognizeRegion(screenshot, 0.03f, 0.56f, 0.97f, 0.97f, timeoutMs);
        if (raw.isEmpty()) {
            return new OcrResult("", "", TeamRocketPolicy.RocketOpponentType.UNKNOWN);
        }
        String norm = TeamRocketPolicy.normalizeOcrText(raw);
        TeamRocketPolicy.RocketOpponentType type = TeamRocketPolicy.matchTaunt(raw);
        return new OcrResult(raw, norm, type);
    }

    public static void close() {
        synchronized (RocketOcrHelper.class) {
            if (recognizer != null) {
                recognizer.close();
                recognizer = null;
            }
        }
    }
}
