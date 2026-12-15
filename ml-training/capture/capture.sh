#!/usr/bin/env bash
# Capture automatique de screenshots depuis un appareil Android (adb).
#
# Usage :
#   ./capture.sh <dossier_sortie> [intervalle_ms]
#
# Lancez-le PUIS naviguez manuellement dans Pokemon GO sur les ecrans cibles :
#   - liste d'amis (friendsScreen)
#   - profil d'un ami (friendProfileScreen)
#   - ecran de progression XP / level-up (xpProgressScreen)
#   - carte, pokestop, rencontre (pour re-entrainer les modeles existants)
# Chaque screenshot est enregistre avec un timestamp. Triez ensuite les images
# dans dataset/<classe>/ a la main (ou via CVAT / Roboflow).

set -euo pipefail

OUT="${1:?usage: capture.sh <dossier_sortie> [intervalle_ms]}"
INTERVAL_MS="${2:-500}"

mkdir -p "$OUT"
TMP=/sdcard/regibot_capture
adb shell mkdir -p "$TMP"

echo "Capture dans $OUT toutes les ${INTERVAL_MS} ms — Ctrl+C pour arreter"
n=0
while true; do
    adb shell screencap -p "$TMP/shot.png" 2>/dev/null
    adb pull "$TMP/shot.png" "$OUT/$(date +%Y%m%d_%H%M%S_%3N)_$n.png" >/dev/null 2>&1
    n=$((n+1))
    sleep "$(python3 -c "print($INTERVAL_MS/1000)")"
done
