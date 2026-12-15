#!/usr/bin/env python3
"""
Entraîne le détecteur d'objets (YOLOv8 -> .tflite) pour model_detector_friendship.tflite.

Dataset attendu au format YOLO (images + labels .txt, une annotation par ligne :
"<classe> <x_centre> <y_centre> <largeur> <hauteur>" normalisés 0..1) :

    dataset-yolo/
      data.yaml        (names: [heart_filled, heart_empty, gift_available, send_gift, open_gift, friend_row])
      images/train/…   + labels/train/…
      images/val/…     + labels/val/…

Annotation : labelImg (pip install labelImg), CVAT.ai ou Roboflow (export YOLOv8).

Usage :
    python train_detector.py dataset-yolo/data.yaml model_detector_friendship.tflite
"""
import sys
from ultralytics import YOLO

def main():
    data_yaml = sys.argv[1] if len(sys.argv) > 1 else "dataset-yolo/data.yaml"
    out = sys.argv[2] if len(sys.argv) > 2 else "model_detector_friendship.tflite"

    model = YOLO("yolov8n.pt")  # nano : léger, compatible mobile ; passer à yolov8s.pt si meilleur accuracy
    model.train(data=data_yaml, epochs=100, imgsz=640, patience=20)
    metrics = model.val()
    print(f"mAP50-95: {metrics.box.map:.3f}")
    model.export(format="tflite", imgsz=640, name=out.replace(".tflite", ""))
    print(f"Modele exporte : {out}")

if __name__ == "__main__":
    main()
