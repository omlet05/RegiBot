#!/usr/bin/env python3
"""
Entraîne le classifieur d'écran (model_classifier_screen_vX.tflite).

Dataset attendu (images triées par classe) :
    dataset/
      mapScreen/          *.png
      pokestopScreen/     *.png
      encounterScreen/   *.png
      rewardScreen/      *.png
      eggScreen/         *.png
      menusScreen/       *.png
      xpProgressScreen/  *.png   <- NOUVELLE classe (issue #3/#4 : ne jamais cliquer l'oeuf)
      friendsScreen/     *.png   <- NOUVELLE classe (liste d'amis)
      friendProfileScreen/*.png  <- NOUVELLE classe (profil ami, coeurs d'amitié)

Usage :
    python train_classifier.py dataset/ model_classifier_screen_v6.tflite

Le .tflite produit inclut les labels (metadata) — requis par MediaPipe ImageClassifier.
"""
import sys
from pathlib import Path

from tflite_model_maker import image_classifier
from tflite_model_maker.image_classifier import DataLoader

def main():
    data_dir = Path(sys.argv[1] if len(sys.argv) > 1 else "dataset")
    out = sys.argv[2] if len(sys.argv) > 2 else "model_classifier_screen_v6.tflite"

    data = DataLoader.from_folder(data_dir)
    # MobileNetV2, 10 epochs par défaut ; augmenter epochs (ex: 30) si dataset > ~500 img/classe
    model = image_classifier.create(data, epochs=20, batch_size=16)
    model.export_tflite(out, with_metadata=True)
    model.evaluate(data)
    print(f"Modele exporte : {out}")

if __name__ == "__main__":
    main()
