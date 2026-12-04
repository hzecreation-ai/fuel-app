#!/usr/bin/env bash
# Ticket 020 (ENF-9) : mesure du démarrage à froid avec `adb shell am start -W`.
#
# Usage : scripts/cold-start.sh [nombre d'essais, 10 par défaut] [paquet, com.hze.kerozen.debug par défaut ; com.hze.kerozen pour la version Play]
# Prérequis : un seul appareil branché (ou ANDROID_SERIAL défini), l'appli installée, l'accord santé déjà accepté
# (sinon on mesure l'écran d'accueil du premier lancement). Protocole complet : docs/tickets/020-*.md.
#
# Chaque essai : arrêt forcé du processus (démarrage à froid), pause de 2 s, lancement de l'activité principale et
# lecture de « TotalTime » (ms, jusqu'à la première image de l'appli : l'écran de démarrage reste affiché tant que le
# profil n'est pas lu, ce temps est donc compris). Affiche chaque essai puis le minimum, la médiane et le maximum.
set -euo pipefail

runs="${1:-10}"
package="${2:-com.hze.kerozen.debug}"
activity="${package}/app.fuel.MainActivity"

if ! adb get-state >/dev/null 2>&1; then
    echo "Aucun appareil adb disponible." >&2
    exit 1
fi

times=()
for i in $(seq 1 "$runs"); do
    adb shell am force-stop "$package"
    sleep 2
    total=$(adb shell am start -W -n "$activity" | tr -d '\r' | awk -F': ' '/^TotalTime/ {print $2}')
    if [ -z "$total" ]; then
        echo "Essai $i : TotalTime absent (activité introuvable ?)" >&2
        exit 1
    fi
    echo "Essai $i : ${total} ms"
    times+=("$total")
    sleep 1
done
adb shell am force-stop "$package"

sorted=($(printf '%s\n' "${times[@]}" | sort -n))
count=${#sorted[@]}
if [ $((count % 2)) -eq 1 ]; then
    median=${sorted[$((count / 2))]}
else
    median=$(( (sorted[count / 2 - 1] + sorted[count / 2]) / 2 ))
fi
echo "Démarrage à froid sur $count essais : min ${sorted[0]} ms, médiane ${median} ms, max ${sorted[$((count - 1))]} ms (exigence ENF-9 : ≤ 2000 ms)"
