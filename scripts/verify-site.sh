#!/usr/bin/env bash
# Vérifie que le site en ligne (Cloudflare Pages) sert exactement les fichiers de site/ de la copie de travail
# (ticket 122). Utilisé par .github/workflows/site-verification.yml ; lançable en local depuis la racine du dépôt :
#   scripts/verify-site.sh                         # compare https://kerozen.pages.dev à site/, attend jusqu'à 10 min
#   MAX_WAIT_SECONDS=0 scripts/verify-site.sh      # un seul essai
# Variables (toutes facultatives) :
#   SITE_URL          adresse du site (défaut https://kerozen.pages.dev)
#   SITE_DIR          dossier publié (défaut site)
#   MAX_WAIT_SECONDS  attente maximale avant échec (défaut 600)
#   RETRY_SECONDS     pause entre deux essais (défaut 30)
#   CACHE_BUSTER      valeur du paramètre anti-cache ?v= (défaut : SHA du commit, sinon l'heure)
# Lecture seule, aucun secret. Code de sortie 0 si tout est identique, 1 sinon.
set -euo pipefail

SITE_URL="${SITE_URL:-https://kerozen.pages.dev}"
SITE_URL="${SITE_URL%/}"
SITE_DIR="${SITE_DIR:-site}"
MAX_WAIT_SECONDS="${MAX_WAIT_SECONDS:-600}"
RETRY_SECONDS="${RETRY_SECONDS:-30}"
COMMIT="${GITHUB_SHA:-$(git rev-parse HEAD)}"
CACHE_BUSTER="${CACHE_BUSTER:-${GITHUB_SHA:-$(date +%s)}}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/null}"

# Fichiers suivis par Git sous site/. _headers et _redirects sont lus par Cloudflare (en-têtes, redirections) et ne
# sont pas servis : exclus. Leur effet n'est pas vérifié ici. Liste séparée par des octets nuls (-z) : noms avec
# espaces ou accents transmis tels quels (sans les guillemets et échappements octaux de core.quotePath).
files=()
while IFS= read -r -d '' f; do
  case "$f" in
    "$SITE_DIR/_headers" | "$SITE_DIR/_redirects") ;;
    *) files+=("$f") ;;
  esac
done < <(git ls-files -z -- "$SITE_DIR")
if [ "${#files[@]}" -eq 0 ]; then
  echo "Aucun fichier suivi dans $SITE_DIR/ : rien à vérifier (lancer le script depuis la racine du dépôt)." >&2
  exit 1
fi

# Encode un chemin pour l'URL (octet par octet, UTF-8) : seuls A-Z a-z 0-9 - . _ ~ et / restent tels quels.
urlencode_path() {
  local LC_ALL=C s="$1" out="" c i
  for (( i = 0; i < ${#s}; i++ )); do
    c="${s:i:1}"
    case "$c" in
      [A-Za-z0-9._~/-]) out+="$c" ;;
      *) out+="$(printf '%%%02X' "'$c")" ;;
    esac
  done
  printf '%s' "$out"
}

# Adresse publique d'un fichier. Pages sert les pages sans « .html » (/aide.html répond 308 vers /aide) et
# index.html sur « / ». 404.html est servi (statut 404) pour toute adresse inconnue.
url_of() {
  local p
  p="$(urlencode_path "${1#"$SITE_DIR"/}")"
  case "$p" in
    index.html) echo "$SITE_URL/" ;;
    */index.html) echo "$SITE_URL/${p%index.html}" ;;
    404.html) echo "$SITE_URL/verification-site-adresse-inexistante" ;;
    *.html) echo "$SITE_URL/${p%.html}" ;;
    *) echo "$SITE_URL/$p" ;;
  esac
}

# Empreinte SHA-256 du contenu servi, ou « erreur:<statut HTTP> ». Le paramètre ?v= (changé à chaque essai)
# contourne les caches intermédiaires (la clé de cache de Cloudflare inclut la requête) ; Pages sert le même fichier
# quelle que soit la requête. Pas d'en-tête Accept-Encoding : contenu non compressé, comparable octet pour octet.
remote_hash() {
  local url="$1" expected_status="$2" tmp status
  tmp="$(mktemp)"
  status="$(curl -sS -L --max-time 20 -o "$tmp" -w '%{http_code}' "$url?v=$CACHE_BUSTER-$attempt" 2>/dev/null)" || status="000"
  if [ "$status" = "$expected_status" ]; then
    sha256sum "$tmp" | cut -d' ' -f1
  else
    echo "erreur:HTTP $status"
  fi
  rm -f "$tmp"
}

diffs=()
check_all() {
  local f url want got expected
  diffs=()
  for f in "${files[@]}"; do
    want="$(sha256sum "$f" | cut -d' ' -f1)"
    url="$(url_of "$f")"
    expected=200
    [ "$f" = "$SITE_DIR/404.html" ] && expected=404
    got="$(remote_hash "$url" "$expected")"
    if [ "$got" != "$want" ]; then
      case "$got" in
        erreur:*) diffs+=("$f -> $url (${got#erreur:}, attendu $expected)") ;;
        *) diffs+=("$f -> $url (contenu différent)") ;;
      esac
    fi
  done
  [ "${#diffs[@]}" -eq 0 ]
}

echo "Comparaison de $SITE_URL avec $SITE_DIR/ (commit ${COMMIT:0:7}, ${#files[@]} fichiers)."
start=$(date +%s)
attempt=1
while true; do
  if check_all; then
    echo "Site à jour : ${#files[@]} fichiers identiques au commit ${COMMIT:0:7} (essai $attempt)." | tee -a "$SUMMARY"
    exit 0
  fi
  elapsed=$(( $(date +%s) - start ))
  if [ "$elapsed" -ge "$MAX_WAIT_SECONDS" ]; then
    {
      echo "ÉCHEC : $SITE_URL ne correspond pas au commit ${COMMIT:0:7} après ${elapsed} s ($attempt essai(s))."
      echo "Fichiers en écart (${#diffs[@]}) :"
      printf -- '- %s\n' "${diffs[@]}"
      echo
      echo "Que faire :"
      echo "1. Cloudflare > Workers & Pages > kerozen > Deployments : la ligne du commit ${COMMIT:0:7} est-elle"
      echo "   « skipped », en échec ou encore en cours ?"
      echo "2. Contournement immédiat : menu « ... » de cette ligne > « Retry deployment », attendre « Success »,"
      echo "   puis relancer ce contrôle (GitHub > Actions > Site publié > Run workflow, branche develop)."
      echo "3. Si la ligne est « skipped » : vérifier Settings > Build > Build watch paths (Include = site/*,"
      echo "   Exclude vide). Voir docs/deploiement.md, section « Site Kerozen »."
    } | tee -a "$SUMMARY"
    exit 1
  fi
  echo "Essai $attempt : ${#diffs[@]} fichier(s) pas encore à jour (premier : ${diffs[0]}). Nouvel essai dans ${RETRY_SECONDS} s."
  attempt=$((attempt + 1))
  sleep "$RETRY_SECONDS"
done
