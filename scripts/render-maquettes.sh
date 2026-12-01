#!/usr/bin/env bash
# Rend en PNG les maquettes SVG de docs/design avec Edge ou Chrome sans interface, pour que les designers
# puissent vérifier leur dessin (ils n'ont pas de navigateur) et pour montrer les maquettes au porteur.
#
#   scripts/render-maquettes.sh once <nom>             rend docs/design/<nom>.svg une fois
#   scripts/render-maquettes.sh watch [motif] [durée]  rend chaque docs/design/<motif> modifié
#                                                      (défaut : 024-direction-*.svg) pendant <durée> s (défaut : 7200)
#
# Sorties dans docs/design/rendus/ (« direction- » est retiré du nom) :
#   <nom>.png          vue d'ensemble
#   <nom>-ecranN.png   zoom x2 sur l'écran N ; gabarit attendu : écrans de 360 x 780 à x = 30 + 390 x (N - 1), y = 96
# Les polices chargées par @import (Google Fonts) sont rendues si le poste est en ligne.
# Pour arrêter la surveillance : créer le fichier docs/design/rendus/.stop
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DESIGN="$ROOT/docs/design"
OUT="$DESIGN/rendus"
TMP="${TMPDIR:-/tmp}/render-maquettes"
mkdir -p "$OUT" "$TMP"

BROWSER=""
for candidate in \
  "/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe" \
  "/c/Program Files/Microsoft/Edge/Application/msedge.exe" \
  "/c/Program Files/Google/Chrome/Application/chrome.exe" \
  "$(command -v google-chrome 2>/dev/null)" \
  "$(command -v chromium 2>/dev/null)"; do
  if [ -n "$candidate" ] && [ -x "$candidate" ]; then BROWSER="$candidate"; break; fi
done
if [ -z "$BROWSER" ]; then echo "Aucun navigateur Edge ou Chrome trouvé." >&2; exit 1; fi

# Chemins et adresses au format attendu par le navigateur (Windows sous Git Bash, inchangés ailleurs).
native() { if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else echo "$1"; fi; }
url() { if command -v cygpath >/dev/null 2>&1; then echo "file:///$(cygpath -m "$1")"; else echo "file://$1"; fi; }

shot() { # adresse, fichier PNG, largeur, hauteur, échelle, numéro de profil
  "$BROWSER" --headless=new --disable-gpu --hide-scrollbars --virtual-time-budget=8000 \
    --user-data-dir="$(native "$TMP/profil-$6")" --force-device-scale-factor="$5" \
    --screenshot="$(native "$2")" --window-size="$3,$4" "$1" >/dev/null 2>&1
}

render() { # nom du fichier SVG, sans extension
  local base="$1" svg="$DESIGN/$1.svg" name dims w h n i left
  if [ ! -e "$svg" ]; then echo "Introuvable : $svg" >&2; return 1; fi
  name="${base/direction-/}"
  dims=$(head -c 800 "$svg" | grep -o 'width="[0-9]*" height="[0-9]*"' | head -1)
  w=$(echo "$dims" | sed 's/width="\([0-9]*\)".*/\1/')
  h=$(echo "$dims" | sed 's/.*height="\([0-9]*\)"/\1/')
  if [ -z "$w" ] || [ -z "$h" ]; then w=1980; h=940; fi
  n=$(( (w - 30) / 390 ))
  for i in $(seq 0 $((n - 1))); do
    left=$(( 20 + 390 * i ))
    cat > "$TMP/$name-$i.html" <<EOF
<!doctype html><html><body style="margin:0;overflow:hidden;background:#E7E8EC">
<iframe src="$(url "$svg")" style="border:0;width:${w}px;height:${h}px;position:absolute;left:-${left}px;top:-86px"></iframe>
</body></html>
EOF
    shot "$(url "$TMP/$name-$i.html")" "$OUT/$name-ecran$((i + 1)).png" 380 800 2 $((i + 1)) &
  done
  wait
  # La vue d'ensemble en dernier : sa date sert de témoin « rendu à jour ».
  shot "$(url "$svg")" "$OUT/$name.png" "$w" "$h" 1 0
  echo "$(date +%H:%M:%S) $name.png + $n zooms (${w}x${h})"
}

case "${1:-}" in
  once)
    render "${2:?nom du fichier SVG, sans extension}"
    ;;
  watch)
    pattern="${2:-024-direction-*.svg}"
    end=$(( $(date +%s) + ${3:-7200} ))
    rm -f "$OUT/.stop"
    while [ ! -e "$OUT/.stop" ] && [ "$(date +%s)" -lt "$end" ]; do
      for svg in "$DESIGN"/$pattern; do
        [ -e "$svg" ] || continue
        base=$(basename "$svg" .svg)
        png="$OUT/${base/direction-/}.png"
        # Attendre que le fichier soit stable (2 s sans écriture).
        [ $(( $(date +%s) - $(stat -c %Y "$svg") )) -ge 2 ] || continue
        if [ ! -e "$png" ] || [ "$svg" -nt "$png" ]; then render "$base"; fi
      done
      sleep 3
    done
    rm -f "$OUT/.stop"
    ;;
  *)
    sed -n '2,13p' "$0"
    exit 2
    ;;
esac
