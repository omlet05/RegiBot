#!/usr/bin/env python3
"""
Entraîne le classifieur d'écran RegiBot v7 (MobileNetV2 -> TFLite float32, 256x256).

Améliorations par rapport à v6 (train_classifier_custom.py conservé intact) :
- Découverte automatique de toutes les classes non vides dans dataset/
  (inclut rocketDialogueScreen, rocketPartyScreen, rocketBattleScreen,
  rocketRewardScreen ; ignore proprement les dossiers vides comme eggScreen
  avec un avertissement clair).
- Split train/val stratifié par classe (garantit que les classes à 1 image
  restent dans le train et ne disparaissent pas dans la validation).
- Pondération de classes équilibrée (inverse frequency, plafonnée via
  MAX_CLASS_WEIGHT, défaut 6.0) pour éviter que les classes majoritaires
  (ex. friendsScreen) n'écrasent les classes minoritaires (encounterScreen, rocket*).
- Data augmentation réaliste uniquement sur le train :
  * Légère translation / zoom / rotation (pas de flip horizontal : UI asymétrique)
  * Jitter luminosité / contraste / saturation
  * Simulation de filtre lumière bleue / teinte chaude (tolérance Twilight / Night Shift)
- Contrat d'entrée/sortie TFLite identique à v6 (preprocess_input appliqué hors
  du graphe exporté, sortie softmax float32, labels alphabétiques séparés).

Usage :
    python3 train_classifier_v7.py [data_dir] [out_model] [out_labels]

Défauts :
    data_dir   = ../dataset
    out_model  = model_classifier_screen_v7.tflite
    out_labels = labels_classifier_v7.txt

Variables d'environnement optionnelles :
    EPOCHS           (défaut: 30)
    BATCH_SIZE       (défaut: 16)
    VAL_SPLIT        (défaut: 0.2)
    MAX_CLASS_WEIGHT (défaut: 6.0)
    SEED             (défaut: 42)
    TWILIGHT_PROB    (défaut: 0.4)
"""
from __future__ import annotations

import os
import random
import sys
import tempfile
from pathlib import Path

IMG_SIZE = 256
IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".webp", ".bmp"}

EPOCHS = int(os.environ.get("EPOCHS", "30"))
BATCH_SIZE = int(os.environ.get("BATCH_SIZE", "16"))
VAL_SPLIT = float(os.environ.get("VAL_SPLIT", "0.2"))
MAX_CLASS_WEIGHT = float(os.environ.get("MAX_CLASS_WEIGHT", "6.0"))
SEED = int(os.environ.get("SEED", "42"))
TWILIGHT_PROB = float(os.environ.get("TWILIGHT_PROB", "0.4"))


def discover_dataset(
    data_dir: Path,
    val_split: float = VAL_SPLIT,
    seed: int = SEED,
) -> tuple[list[str], list[str], list[int], list[str], list[int], dict[str, int], dict[str, int]]:
    """
    Parcourt data_dir/<classe>/, ignore les dossiers vides avec un avertissement,
    et effectue un split train/val stratifié déterministe par classe.
    """
    if not data_dir.is_dir():
        raise FileNotFoundError(f"Dataset directory not found: {data_dir}")

    rng = random.Random(seed)
    class_dirs = sorted(p for p in data_dir.iterdir() if p.is_dir())

    class_names: list[str] = []
    train_paths: list[str] = []
    train_labels: list[int] = []
    val_paths: list[str] = []
    val_labels: list[int] = []
    train_counts: dict[str, int] = {}
    val_counts: dict[str, int] = {}

    for cls_dir in class_dirs:
        files = sorted(
            str(p)
            for p in cls_dir.iterdir()
            if p.is_file() and p.suffix.lower() in IMAGE_EXTENSIONS
        )
        if not files:
            print(f"[WARN] Skipping empty class directory: {cls_dir.name}")
            continue

        class_idx = len(class_names)
        class_names.append(cls_dir.name)
        rng.shuffle(files)

        if len(files) == 1:
            print(
                f"[WARN] Class '{cls_dir.name}' has only 1 image: "
                "placing it in train only (0 val samples)."
            )
            cls_train = files
            cls_val: list[str] = []
        else:
            val_n = min(len(files) - 1, max(1, round(len(files) * val_split)))
            cls_val = files[:val_n]
            cls_train = files[val_n:]

        train_paths.extend(cls_train)
        train_labels.extend([class_idx] * len(cls_train))
        val_paths.extend(cls_val)
        val_labels.extend([class_idx] * len(cls_val))
        train_counts[cls_dir.name] = len(cls_train)
        val_counts[cls_dir.name] = len(cls_val)

    if not class_names:
        raise ValueError(f"No non-empty class directories found in {data_dir}")

    return (
        class_names,
        train_paths,
        train_labels,
        val_paths,
        val_labels,
        train_counts,
        val_counts,
    )


def compute_class_weights(
    class_names: list[str],
    train_counts: dict[str, int],
    max_weight: float = MAX_CLASS_WEIGHT,
) -> dict[int, float]:
    """
    Calcule des poids de classes inverse-frequency plafonnés à max_weight :
        raw_w = total_train / (num_classes * count_i)
        applied_w = min(raw_w, max_weight)
    """
    num_classes = len(class_names)
    total_train = sum(train_counts.values())
    class_weight: dict[int, float] = {}

    print("\nClass distribution & weights:")
    print(f"  {'Class':<24} {'Train':>6} {'Raw W':>8} {'Applied W':>10}")
    print(f"  {'-' * 24} {'-' * 6} {'-' * 8} {'-' * 10}")
    for idx, name in enumerate(class_names):
        count = train_counts[name]
        raw_w = total_train / (num_classes * count)
        applied_w = min(raw_w, max_weight)
        class_weight[idx] = round(applied_w, 4)
        print(f"  {name:<24} {count:>6} {raw_w:>8.2f} {applied_w:>10.2f}")
    print()

    return class_weight


def build_datasets(
    tf,
    train_paths: list[str],
    train_labels: list[int],
    val_paths: list[str],
    val_labels: list[int],
    batch_size: int = BATCH_SIZE,
    seed: int = SEED,
    twilight_prob: float = TWILIGHT_PROB,
):
    """Construit les tf.data.Dataset avec augmentation (train uniquement) + preprocess MobileNetV2."""
    from tensorflow.keras import layers

    spatial_aug = tf.keras.Sequential(
        [
            layers.RandomTranslation(height_factor=0.04, width_factor=0.04, fill_mode="nearest"),
            layers.RandomZoom(height_factor=(-0.06, 0.06), width_factor=(-0.06, 0.06), fill_mode="nearest"),
            layers.RandomRotation(factor=0.015, fill_mode="nearest"),
        ],
        name="spatial_augmentation",
    )

    def decode_image(path: str, label: int):
        raw = tf.io.read_file(path)
        img = tf.image.decode_image(raw, channels=3, expand_animations=False)
        img.set_shape([None, None, 3])
        img = tf.image.resize(img, [IMG_SIZE, IMG_SIZE], method="bilinear")
        img = tf.cast(img, tf.float32)  # [0, 255]
        return img, label

    def apply_twilight_tint(img):
        """Simule un filtre anti-lumière bleue (ex. Twilight / Night Shift)."""
        def _warm():
            r_gain = tf.random.uniform([], 1.00, 1.18)
            g_gain = tf.random.uniform([], 0.85, 1.02)
            b_gain = tf.random.uniform([], 0.55, 0.90)
            gains = tf.stack([r_gain, g_gain, b_gain])
            return img * tf.reshape(gains, [1, 1, 3])

        do_tint = tf.random.uniform([]) < twilight_prob
        return tf.cond(do_tint, _warm, lambda: img)

    def augment_train(img, label):
        # Jitter photométrique
        img = tf.image.random_brightness(img, max_delta=25.0)
        img = tf.image.random_contrast(img, lower=0.80, upper=1.20)
        img = tf.image.random_saturation(img, lower=0.70, upper=1.30)
        img = apply_twilight_tint(img)
        img = tf.clip_by_value(img, 0.0, 255.0)
        # Légères déformations géométriques (pas de flip horizontal : UI asymétrique)
        img = spatial_aug(img, training=True)
        img = tf.clip_by_value(img, 0.0, 255.0)
        return img, label

    def preprocess(img, label):
        return tf.keras.applications.mobilenet_v2.preprocess_input(img), label

    train_ds = (
        tf.data.Dataset.from_tensor_slices((train_paths, train_labels))
        .shuffle(buffer_size=len(train_paths), seed=seed, reshuffle_each_iteration=True)
        .map(decode_image, num_parallel_calls=tf.data.AUTOTUNE)
        .map(augment_train, num_parallel_calls=tf.data.AUTOTUNE)
        .map(preprocess, num_parallel_calls=tf.data.AUTOTUNE)
        .batch(batch_size)
        .prefetch(tf.data.AUTOTUNE)
    )

    val_ds = (
        tf.data.Dataset.from_tensor_slices((val_paths, val_labels))
        .map(decode_image, num_parallel_calls=tf.data.AUTOTUNE)
        .map(preprocess, num_parallel_calls=tf.data.AUTOTUNE)
        .batch(batch_size)
        .prefetch(tf.data.AUTOTUNE)
    )

    return train_ds, val_ds


def print_per_class_val_report(tf, model, val_ds, class_names: list[str]) -> None:
    """Affiche un résumé rapide de la précision par classe sur le jeu de validation."""
    import numpy as np

    y_true = []
    y_pred = []
    for batch_x, batch_y in val_ds:
        preds = model.predict(batch_x, verbose=0)
        y_true.extend(batch_y.numpy().tolist())
        y_pred.extend(np.argmax(preds, axis=1).tolist())

    if not y_true:
        print("[WARN] No validation samples available for per-class report.")
        return

    print("\nPer-class validation accuracy:")
    for idx, name in enumerate(class_names):
        indices = [i for i, t in enumerate(y_true) if t == idx]
        if not indices:
            print(f"  {name:<24} n/a (0 val samples)")
            continue
        correct = sum(1 for i in indices if y_pred[i] == idx)
        print(f"  {name:<24} {correct:>3}/{len(indices):<3} ({100.0 * correct / len(indices):5.1f}%)")


def main() -> None:
    script_dir = Path(__file__).resolve().parent
    data_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else script_dir.parent / "dataset"
    out_model = Path(sys.argv[2]) if len(sys.argv) > 2 else script_dir / "model_classifier_screen_v7.tflite"
    out_labels = Path(sys.argv[3]) if len(sys.argv) > 3 else script_dir / "labels_classifier_v7.txt"

    (
        class_names,
        train_paths,
        train_labels,
        val_paths,
        val_labels,
        train_counts,
        val_counts,
    ) = discover_dataset(data_dir, val_split=VAL_SPLIT, seed=SEED)

    print(
        f"Discovered {len(class_names)} non-empty classes "
        f"(train={len(train_paths)}, val={len(val_paths)}, total={len(train_paths) + len(val_paths)}):"
    )
    for name in class_names:
        print(f"  - {name}: train={train_counts[name]}, val={val_counts[name]}")

    class_weight = compute_class_weights(class_names, train_counts, max_weight=MAX_CLASS_WEIGHT)

    import tensorflow as tf
    from tensorflow.keras import callbacks, layers, models, optimizers

    tf.keras.utils.set_random_seed(SEED)

    train_ds, val_ds = build_datasets(
        tf,
        train_paths,
        train_labels,
        val_paths,
        val_labels,
        batch_size=BATCH_SIZE,
        seed=SEED,
        twilight_prob=TWILIGHT_PROB,
    )

    base = tf.keras.applications.MobileNetV2(
        input_shape=(IMG_SIZE, IMG_SIZE, 3),
        include_top=False,
        weights="imagenet",
    )
    base.trainable = False

    model = models.Sequential(
        [
            base,
            layers.GlobalAveragePooling2D(),
            layers.Dropout(0.3),
            layers.Dense(len(class_names), activation="softmax"),
        ]
    )

    early_stop = callbacks.EarlyStopping(
        monitor="val_loss",
        patience=6,
        restore_best_weights=True,
    )

    # Phase 1 : tête de classification
    model.compile(
        optimizer=optimizers.Adam(1e-3),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )
    print(f"\nPhase 1: training classification head ({EPOCHS} epochs max)...")
    model.fit(
        train_ds,
        validation_data=val_ds,
        epochs=EPOCHS,
        class_weight=class_weight,
        callbacks=[early_stop],
    )

    # Phase 2 : fine-tuning léger des dernières couches du backbone
    base.trainable = True
    for layer in base.layers[:-30]:
        layer.trainable = False
    ft_epochs = max(5, EPOCHS // 3)
    model.compile(
        optimizer=optimizers.Adam(1e-5),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )
    print(f"\nPhase 2: fine-tuning top 30 MobileNetV2 layers ({ft_epochs} epochs max)...")
    model.fit(
        train_ds,
        validation_data=val_ds,
        epochs=ft_epochs,
        class_weight=class_weight,
        callbacks=[early_stop],
    )

    loss, acc = model.evaluate(val_ds, verbose=0)
    print(f"\nValidation loss: {loss:.4f} | Validation accuracy: {acc:.3f}")
    print_per_class_val_report(tf, model, val_ds, class_names)

    # Keras 3 -> from_keras_model plante (LLVM) : on passe par SavedModel
    with tempfile.TemporaryDirectory(prefix="regibot_cls_v7_") as saved_dir:
        model.export(saved_dir)
        converter = tf.lite.TFLiteConverter.from_saved_model(saved_dir)
        converter.optimizations = set()  # float32 : compatibilité maximale
        tflite_model = converter.convert()

    out_model.parent.mkdir(parents=True, exist_ok=True)
    out_labels.parent.mkdir(parents=True, exist_ok=True)
    out_model.write_bytes(tflite_model)
    out_labels.write_text("\n".join(class_names) + "\n", encoding="utf-8")
    print(
        f"\nOK -> {out_model} ({len(tflite_model) // 1024} KiB), "
        f"labels -> {out_labels} ({len(class_names)} classes)"
    )


if __name__ == "__main__":
    main()
