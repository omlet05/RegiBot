#!/usr/bin/env python3
"""
Entraîne le classifieur d'écran RegiBot (MobileNetV2 -> TFLite float32, 256x256).

- Dataset : dossier par classe (dataset/<classe>/*.png|jpg)
- Sortie : un .tflite + un fichier labels (ordre = class_indices de Keras, alphabétique)
- Les labels sont embarqués séparément (assets/labels_classifier.txt) : ModelHandler les lit
  pour nommer les classes (MediaPipe renvoie alors l'index, on mappe via ce fichier).

Usage : python train_classifier_custom.py ../dataset model_classifier_screen_v6.tflite labels_classifier.txt
"""
import sys
from pathlib import Path

import tensorflow as tf
from tensorflow.keras import layers, models, optimizers

IMG = 256
EPOCHS = int(__import__("os").environ.get("EPOCHS", "30"))

def load_dataset(data_dir: Path):
    ds = tf.keras.utils.image_dataset_from_directory(
        data_dir, labels="inferred", label_mode="int",
        image_size=(IMG, IMG), batch_size=16, validation_split=0.2,
        subset="training", seed=42)
    val = tf.keras.utils.image_dataset_from_directory(
        data_dir, labels="inferred", label_mode="int",
        image_size=(IMG, IMG), batch_size=16, validation_split=0.2,
        subset="validation", seed=42)
    class_names = ds.class_names
    # Normalisation 0..1 (MobileNetV2 attend [0,1] via preprocess_input ; on fait /255 puis preprocess)
    def prep(x, y):
        return tf.keras.applications.mobilenet_v2.preprocess_input(x), y
    return ds.map(prep).prefetch(tf.data.AUTOTUNE), val.map(prep).prefetch(tf.data.AUTOTUNE), class_names

def main():
    data_dir = Path(sys.argv[1] if len(sys.argv) > 1 else "../dataset")
    out_model = sys.argv[2] if len(sys.argv) > 2 else "model_classifier_screen_v6.tflite"
    out_labels = sys.argv[3] if len(sys.argv) > 3 else "labels_classifier.txt"

    train, val, class_names = load_dataset(data_dir)
    print(f"Classes ({len(class_names)}): {class_names}")

    base = tf.keras.applications.MobileNetV2(
        input_shape=(IMG, IMG, 3), include_top=False, weights="imagenet")
    base.trainable = False  # transfer learning : on ne fige que le backbone

    model = models.Sequential([
        base,
        layers.GlobalAveragePooling2D(),
        layers.Dropout(0.3),
        layers.Dense(len(class_names), activation="softmax"),
    ])
    model.compile(optimizer=optimizers.Adam(1e-3),
                  loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    model.fit(train, validation_data=val, epochs=EPOCHS)

    # Fine-tuning léger des dernières couches du backbone
    base.trainable = True
    for layer in base.layers[:-30]:
        layer.trainable = False
    model.compile(optimizer=optimizers.Adam(1e-5),
                  loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    model.fit(train, validation_data=val, epochs=max(5, EPOCHS // 3))

    loss, acc = model.evaluate(val)
    print(f"Validation accuracy: {acc:.3f}")

    # Keras 3 -> from_keras_model plante (LLVM) : on passe par SavedModel
    saved = "/tmp/regibot_cls_saved"
    model.export(saved)
    converter = tf.lite.TFLiteConverter.from_saved_model(saved)
    converter.optimizations = set()  # float32 : compatibilité maximale
    tflite_model = converter.convert()
    Path(out_model).write_bytes(tflite_model)
    Path(out_labels).write_text("\n".join(class_names) + "\n")
    print(f"OK -> {out_model} ({len(tflite_model)//1024} Ko), labels -> {out_labels}")

if __name__ == "__main__":
    main()
