#!/usr/bin/env bash
# Déploie RegiBot sur le Pixel et RÉACTIVE automatiquement le service d'accessibilité.
#
# Pourquoi : Android désactive le service d'accessibilité de l'app à CHAQUE réinstallation
# (sécurité système, impossible à contourner côté app). Ce script le réactive via adb en
# préservant les autres services d'accessibilité de l'utilisateur (Twilight, etc.).
#
# Usage :
#   ./deploy.sh                  # device par défaut (Pixel en adb WiFi)
#   ./deploy.sh <serial_adb>     # ex: ./deploy.sh 57301FDCQ009H8  (USB)
#
# Prérequis : JAVA_HOME + ANDROID_HOME configurés (voir ~/.bashrc), adb dans le PATH.

set -euo pipefail

DEVICE="${1:-192.168.129.47:35663}"
PKG="com.juancavr6.regibot"
SERVICE="com.juancavr6.regibot/com.juancavr6.regibot.services.ActionService"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

export JAVA_HOME="${JAVA_HOME:-$HOME/tools/jdk-17.0.21.1+2}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$HOME/tools/git-lfs:$PATH"

ADB="adb -s $DEVICE"

echo "== 1/4 Build + tests unitaires =="
cd "$ROOT/app"
./gradlew assembleDebug testDebugUnitTest --no-daemon --console=plain | tail -3

echo "== 2/4 Installation sur $DEVICE =="
$ADB install -r app/build/outputs/apk/debug/app-debug.apk 2>&1 | tail -1

echo "== 3/4 Réactivation du service d'accessibilité (sans écraser les autres) =="
# Retire toute occurrence existante de RegiBot puis en ajoute une seule (déduplication)
$ADB shell 'settings put secure enabled_accessibility_services "$(settings get secure enabled_accessibility_services | sed "s|:com.juancavr6.regibot/com.juancavr6.regibot.services.ActionService||g; s|^com.juancavr6.regibot/com.juancavr6.regibot.services.ActionService:||; s|^com.juancavr6.regibot/com.juancavr6.regibot.services.ActionService$||"):com.juancavr6.regibot/com.juancavr6.regibot.services.ActionService"'
$ADB shell settings get secure enabled_accessibility_services | tr ':' '\n' | grep regibot

echo "== 4/5 Redémarrage de l'app =="
$ADB shell am force-stop "$PKG"
$ADB shell am start -f 0x10020000 -n "$PKG/.MainActivity" >/dev/null 2>&1

echo "== 5/5 Démarrage automatique du bot (tap START) =="
# Coordonnées du bouton START calibrées sur le Pixel 10 Pro XL (1080x2404).
# MainActivity redirige vers NavigationActivity après ~1,8 s : on attend avant de taper.
sleep 4
$ADB shell input tap 540 256
sleep 2
# Pokémon GO est lancé par l'app au START ; on s'assure qu'il est au premier plan
$ADB shell am start -f 0x10020000 com.nianticlabs.pokemongo/.UnityPlayerActivity >/dev/null 2>&1 || true

echo "OK — RegiBot déployé, ActionService actif et bot démarré."
