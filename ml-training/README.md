# Entraînement des modèles ML de RegiBot

Les modèles `.tflite` de `app/app/src/main/assets/` sont des **Git LFS pointers** dans le repo :
`git lfs pull` les télécharge. Aucun dataset d'entraînement n'est public (l'auteur a entraîné
sur ses propres screenshots annotés) — ce dossier fournit le pipeline complet pour réentraîner /
étendre les modèles sur vos propres captures.

## 1. Capturer les images (adb)

```bash
chmod +x capture/capture.sh
./capture/capture.sh capture_out 500   # 1 screenshot / 500 ms
```

Lancez la capture **puis naviguez manuellement dans Pokémon GO** sur les écrans cibles :
carte, PokéStop, rencontre, récompense, œuf, menus, **liste d'amis**, **profil ami**,
**écran de progression XP (level-up)**. Arrêtez avec Ctrl+C.

## 2. Annoter / classer

- **Classifieur d'écran** : copiez les images dans `dataset/<nomDeClasse>/`
  (classes = noms utilisés dans `ActionLooper` : `mapScreen`, `pokestopScreen`,
  `encounterScreen`, `rewardScreen`, `eggScreen`, `menusScreen`, `xpProgressScreen`,
  `friendsScreen`, `friendProfileScreen`).
- **Détecteur** (`model_detector_friendship.tflite`) : annotez au format YOLO avec
  [labelImg](https://github.com/HumanSignal/labelImg), [CVAT.ai](https://www.cvat.ai) ou
  [Roboflow](https://roboflow.com) (export YOLOv8). Classes : `heart_filled`, `heart_empty`,
  `gift_available`, `send_gift`, `open_gift`, `friend_row`.

> Règle d'or : plusieurs **centaines d'images variées par classe** (résolutions, thèmes jour/nuit,
  fonds différents), sinon le modèle overfit et ne généralise pas.

## 3. Entraîner

```bash
cd train
pip install -r requirements.txt
python train_classifier.py ../dataset model_classifier_screen_v6.tflite
python train_detector.py ../dataset-yolo/data.yaml model_detector_friendship.tflite
```

- Classifieur : TF Lite Model Maker (MobileNetV2), export `.tflite` **avec metadata de labels**
  (obligatoire pour `ImageClassifier` de MediaPipe).
- Détecteur : YOLOv8n → export TFLite (float32, 640 px).

## 4. Déployer

Copiez les `.tflite` dans `app/app/src/main/assets/` (remplacez les pointeurs LFS par les
vrais fichiers, `git lfs track "*.tflite"` déjà en place), rebuild :

```bash
./gradlew assembleDebug
```

Le code de `ActionLooper` reconnaît déjà les classes `xpProgressScreen`, `friendsScreen` et
`friendProfileScreen`, et le détecteur `model_detector_friendship.tflite` est chargé
automatiquement s'il est présent (sinon la feature cadeaux reste désactivée proprement).

## Notes hardware
- L'entraînement YOLO sur CPU est lent : comptez plusieurs heures pour YOLOv8n/100 epochs
  sans GPU. Un GPU (CUDA) ou Google Colab (GPU gratuit) est recommandé.
- Sur mobile, les modèles float32 640 px restent temps réel sur Pixel récent (arm64-v8a).
