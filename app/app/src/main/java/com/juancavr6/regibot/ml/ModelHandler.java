package com.juancavr6.regibot.ml;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.util.Log;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Classifications;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.imageclassifier.ImageClassifier;
import com.google.mediapipe.tasks.vision.imageclassifier.ImageClassifierResult;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult;
import com.juancavr6.regibot.utils.CrashLogger;
import com.juancavr6.regibot.utils.CustomUtils;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.List;

public class ModelHandler {

    public static class Predictor{

        private Interpreter modelInterpreter;
        float[][] output=new float[1][2];

        public Predictor(String modelName, Context context){
            try {
                modelInterpreter = new Interpreter(loadModelFile(modelName, context));
                CrashLogger.log("Started Interpreter");

            }catch (Throwable e){
                Log.e("Interpreter",e.getStackTrace()[0].toString());
                CrashLogger.log("Predictor ERROR: " + e.toString());
            }
        }

        private MappedByteBuffer loadModelFile(String modelName, Context context) throws IOException {
            AssetFileDescriptor fileDescriptor=context.getAssets().openFd(modelName);
            FileInputStream inputStream=new FileInputStream(fileDescriptor.getFileDescriptor());
            FileChannel fileChannel=inputStream.getChannel();
            long startOffset=fileDescriptor.getStartOffset();
            long declareLength=fileDescriptor.getDeclaredLength();

            MappedByteBuffer mappedBuffer = fileChannel.map(FileChannel.MapMode.READ_ONLY,startOffset,declareLength);
            inputStream.close();

            return mappedBuffer;
        }

        public void predict(float[] input) {
            modelInterpreter.run(input,output);
        }
        public float[] getNormalizedInput (int width,int height, float[] input) {
            float[] normalized = new float[input.length];
            normalized[0] = input[0]/width;
            normalized[1] = input[1]/height;
            normalized[2] = input[2]/width;
            normalized[3] = input[3]/height;

            return normalized;
        }


        public float[][] getOutputArray(){
            return output;
        }
        public float getDeltaY(){
            return output[0][0];
        }
        public float getDuration(){
            return output[0][1];
        }

        public float getDenormalizedDeltaY(int height){
            return output[0][0]*height;
        }
        public float getDenormalizedDuration(){
            return output[0][1]*1000;
        }
    }
    public static class Classifier{
        private final ImageClassifier imageClassifier;
        private final Interpreter liteRtInterpreter;
        private final String[] labels;
        private List<Classifications> classification;
        private String topClassName;
        private float topScore = -1f;
        private final boolean useLiteRt;
        // Buffers réutilisables (évite d'allouer ~1 Mo natif à chaque cycle)
        private final int[] pixelBuffer;
        private final java.nio.ByteBuffer inputBuffer;

        private Classifier(ImageClassifier imageClassifier, String[] labels){
            this.imageClassifier = imageClassifier;
            this.liteRtInterpreter = null;
            this.labels = labels;
            this.useLiteRt = false;
            this.pixelBuffer = null;
            this.inputBuffer = null;
        }

        private Classifier(Interpreter liteRtInterpreter, String[] labels){
            this.imageClassifier = null;
            this.liteRtInterpreter = liteRtInterpreter;
            this.labels = labels;
            this.useLiteRt = true;
            this.pixelBuffer = new int[256 * 256];
            this.inputBuffer = java.nio.ByteBuffer.allocateDirect(4 * 256 * 256 * 3)
                    .order(java.nio.ByteOrder.nativeOrder());
        }

        private static MappedByteBuffer loadModelBuffer(String modelName, Context context) throws IOException {
            AssetFileDescriptor fileDescriptor = context.getAssets().openFd(modelName);
            FileInputStream inputStream = new FileInputStream(fileDescriptor.getFileDescriptor());
            FileChannel fileChannel = inputStream.getChannel();
            long startOffset = fileDescriptor.getStartOffset();
            long declareLength = fileDescriptor.getDeclaredLength();
            MappedByteBuffer mappedBuffer = fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declareLength);
            inputStream.close();
            return mappedBuffer;
        }

        // Charge labels_classifier.txt (un label par ligne, ordre = index de sortie du modèle)
        private static String[] loadLabels(Context context){
            try {
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(context.getAssets().open("labels_classifier.txt")));
                java.util.List<String> lines = new java.util.ArrayList<>();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.trim().isEmpty()) lines.add(line.trim());
                }
                reader.close();
                return lines.toArray(new String[0]);
            } catch (Throwable e) {
                CrashLogger.log("Classifier labels ERROR: " + e.toString());
                return new String[0];
            }
        }

        public void classify(Bitmap imageBitMap){
            Bitmap scaled = Bitmap.createScaledBitmap(imageBitMap, 256, 256, true);
            try {
                if (useLiteRt && liteRtInterpreter != null) {
                    scaled.getPixels(pixelBuffer, 0, 256, 0, 0, 256, 256);
                    inputBuffer.clear();
                    for (int px : pixelBuffer) {
                        // MobileNetV2 preprocess_input: [0..255] -> [-1..1]
                        inputBuffer.putFloat(((px >> 16) & 0xFF) / 127.5f - 1.0f);
                        inputBuffer.putFloat(((px >> 8) & 0xFF) / 127.5f - 1.0f);
                        inputBuffer.putFloat((px & 0xFF) / 127.5f - 1.0f);
                    }
                    inputBuffer.rewind();

                    int numClasses = liteRtInterpreter.getOutputTensor(0).shape()[1];
                    float[][] output = new float[1][numClasses];
                    liteRtInterpreter.run(inputBuffer, output);

                    int bestIdx = 0;
                    float bestScore = output[0][0];
                    for (int i = 1; i < numClasses; i++) {
                        if (output[0][i] > bestScore) {
                            bestScore = output[0][i];
                            bestIdx = i;
                        }
                    }
                    // Si labels_classifier.txt a une entrée vide (ex: eggScreen), mapper dynamiquement
                    if (bestIdx >= 0 && bestIdx < labels.length) {
                        topClassName = labels[bestIdx];
                    } else {
                        topClassName = "class_" + bestIdx;
                    }
                    topScore = bestScore;
                    return;
                }
                MPImage mpImage = new BitmapImageBuilder(scaled).build();
                ImageClassifierResult classifierResult = imageClassifier.classify(mpImage);
                classification = classifierResult.classificationResult().classifications();
            } finally {
                if (scaled != imageBitMap && !scaled.isRecycled()) {
                    scaled.recycle();
                }
            }
        }

        public String getClassName(int index){
            if (useLiteRt) return topClassName;
            if(classification == null) return null;
            int classIndex = classification.get(index).categories().get(0).index();
            if (classIndex >= 0 && classIndex < labels.length) return labels[classIndex];
            return classification.get(index).categories().get(0).categoryName();
        }

        public float getScore(int index) {
            if (useLiteRt) return topScore;
            if(classification == null) return -1;
            else return classification.get(index).categories().get(0).score();
        }

        public List<Classifications> getClassificationList(){
            return classification;
        }

        public int findClassIndex(String objectClass){
            if (useLiteRt) return objectClass.equals(topClassName) ? 0 : -1;
            if(classification == null) return -1;
            for(int i = 0 ; i < classification.size() ; i++){
                if(this.getClassName(i).equals(objectClass)) return i;
            }
            return -1;
        }
    }
    public static class Detector{
        private final ObjectDetector objectDetector ;
        private List<Detection> detections ;
        private Detector(ObjectDetector objectDetector){this.objectDetector = objectDetector;}

        public void detect(Bitmap imageBitMap){

            MPImage mpImage = new BitmapImageBuilder(imageBitMap).build();
            ObjectDetectorResult detectionResult = objectDetector.detect(mpImage);

            detections = detectionResult.detections();
        }

        public RectF getBoundingBox(int index) {
            if(detections == null) return null;
            else return detections.get(index).boundingBox();
        }

        public String getClassName(int index) {
            if(detections == null) return null;
            else return detections.get(index).categories().get(0).categoryName();
        }

        public float getScore(int index) {
            if(detections == null) return -1;
            else return detections.get(index).categories().get(0).score();
        }

        public List<Detection> getDetectionList(){
            return detections;
        }

        public int findClassIndex(String objectClass,float threshold){
            if(detections == null) return -1;
            for(int i = 0 ; i < detections.size() ; i++){

                if (this.getScore(i) < threshold ) break;
                else if(CustomUtils.trimAll(this.getClassName(i)).equals(objectClass)) return i;

            }
            return -1;
        }
    }

    public static boolean assetExists(Context context, String assetName) {
        try {
            String[] assets = context.getAssets().list("");
            if (assets == null) return false;
            for (String a : assets) {
                if (assetName.equals(a)) return true;
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }

    public static Detector buildDetector(Context context,String modelName,int maxResults){
        if (!assetExists(context, modelName)) {
            Log.i("TAG", "buildDetector: optional asset missing -> " + modelName);
            CrashLogger.log("Skipped missing Detector: " + modelName);
            return null;
        }

        try {
            ObjectDetector.ObjectDetectorOptions options =
                    ObjectDetector.ObjectDetectorOptions.builder()
                            .setBaseOptions(BaseOptions.builder().setModelAssetPath(modelName).build())
                            .setRunningMode(RunningMode.IMAGE)
                            .setMaxResults(maxResults)
                            .build();
            CrashLogger.log("Built Detector");
            return new Detector(ObjectDetector.createFromOptions(context, options));
        }
        catch (Throwable e) {
            Log.e("TAG", "buildDetector ERROR: "+ e.getMessage() );
            CrashLogger.log("buildDetector ERROR: " + e.toString());
            return null;
        }

    }
    public static Classifier buildClassifier(Context context,String modelName,int maxResults){
        String[] labels = Classifier.loadLabels(context);
        try {
            ImageClassifier.ImageClassifierOptions options =
                    ImageClassifier.ImageClassifierOptions.builder()
                            .setBaseOptions(
                                    BaseOptions.builder().setModelAssetPath(modelName).build())
                            .setRunningMode(RunningMode.IMAGE)
                            .setMaxResults(maxResults)
                            .build();
            CrashLogger.log("Built Classifier (MediaPipe)");
            return new Classifier(ImageClassifier.createFromOptions(context, options), labels);
        } catch (Throwable e) {
            Log.w("TAG", "MediaPipe buildClassifier fallback to LiteRT for " + modelName + ": " + e.getMessage());
            try {
                Interpreter interpreter = new Interpreter(Classifier.loadModelBuffer(modelName, context));
                int outClasses = interpreter.getOutputTensor(0).shape()[1];
                Log.i("TAG", "Built Classifier (LiteRT) for " + modelName
                        + " outClasses=" + outClasses + " labels=" + labels.length);
                CrashLogger.log("Built Classifier (LiteRT) outClasses=" + outClasses);
                return new Classifier(interpreter, labels);
            } catch (Throwable e2) {
                Log.e("TAG", "LiteRT buildClassifier ERROR: " + e2.getMessage());
                CrashLogger.log("buildClassifier ERROR: " + e2.toString());
                return null;
            }
        }
    }
    public static Predictor buildPredictor(Context context,String modelName){
        return new Predictor(modelName, context);
    }





}
