# Ticket 122 — Publication fiable du site Kerozen (Cloudflare Pages)

- **Statut** : terminé (11/12/2026) — CA2, CA3 et CA4 constatés sur la PR #178 (première modification de `site/` après fusion)
- **Historique** : 10/12/2026, étude (devops) ; 10/12/2026, option (a) retenue : avec l'accord du porteur, le chef de projet a réglé Include paths = `site/*` dans Cloudflare (Include était bien vide ; Exclude laissé vide ; rien d'autre changé) ; 10/12/2026, workflow de vérification et doc (devops)
- **Taille** : S
- **Agents** : devops (étude, workflow de vérification), tech-lead (PR), porteur (réglage Cloudflare, secrets éventuels)
- **Dépendances** : 117 (site vitrine), 118 (filtre de chemins de la CI), 120 et 121 (site en ligne, politique de confidentialité servie par le site)

## Contexte
Le site statique `site/` est publié sur https://kerozen.pages.dev par Cloudflare Pages (projet « kerozen »), relié au dépôt GitHub `hzecreation-ai/fuel-app` par l'intégration Git de Cloudflare. Réglages relevés par le porteur le 10/12/2026 : branche de production `develop`, déploiements automatiques activés, pas de commande de build, dossier de sortie `site`, **build watch paths « vides »**, previews désactivées (None), pas de deploy hook.

Symptôme : depuis le 09/12/2026 (heure de Paris), chaque push sur `develop` crée une ligne « Production … skipped » dont le journal ne contient que « Starting build... ». Seul un « Retry deployment » manuel publie. Le premier déploiement (b08e166, 08/12) et e0dbcaf (09/12) ont été publiés automatiquement.

Enjeu : la politique de confidentialité déclarée dans la Play Console est https://kerozen.pages.dev/confidentialite (ticket 120). Une modification fusionnée mais non publiée laisse en ligne un texte périmé sans que personne ne le voie.

## Recherche des causes

### Causes connues d'un « skipped » avec l'intégration Git
| Cause | Ce que dit la source | Chez nous |
|---|---|---|
| Marqueur dans le message du commit de tête : `[CI Skip]`, `[CI-Skip]`, `[Skip CI]`, `[Skip-CI]`, `[CF-Pages-Skip]` (doc GitHub integration) | le build est sauté, pas de check GitHub | **Écartée** : aucun message de `develop` depuis le 07/12 ne contient `skip`, `ci]` ou `cf-pages` (`git log … \| grep -iE`). Les fusions `gh pr merge --merge --subject … --body ""` donnent un message simple (« Fusion PR #NNN : … »), sans marqueur. |
| Déploiements automatiques de production coupés (`production_deployments_enabled: false`, branch deployment controls) | chaque push crée un déploiement « skipped » sans étape | **Peu probable** : le porteur a vu « activés » ; et e0dbcaf est passé tout seul, ce qui serait impossible avec l'automatique coupé. |
| Intégration GitHub cassée (application GitHub désinstallée, liaison orpheline) | **aucune** ligne n'apparaît au push | **Écartée** : les lignes « skipped » apparaissent, donc Cloudflare reçoit bien les pushes. |
| Quota de builds (500/mois en offre gratuite), build en échec | build en file d'attente ou en échec, pas « skipped » | **Écartée** : statut et journal ne correspondent pas ; les « Retry » passent en quelques secondes. |
| **Build watch paths avec une liste d'inclusion vide** (`path_includes: []`) | l'API renvoie `is_skipped: true`, `skip_reason: "path_config"` ; Cloudflare comprend « ne surveiller aucun chemin » et saute **tous** les pushes ; un « Retry » publie normalement (cas documenté dans une PR GitHub publique, même symptôme exact). La valeur par défaut documentée est pourtant `[*]` (tout inclure). | **Cause probable** : le porteur voit « pas de build watch paths », ce qui correspond à une inclusion vide. |

### La règle des 20 commits explique l'exception e0dbcaf
La doc des build watch paths précise que Cloudflare **ignore le filtre de chemins** et construit quand même si un push contient 20 commits ou plus (ou 0 fichier, ou 3000 fichiers ou plus). Comptage sur `develop` (commits apportés par chaque fusion, `git rev-list --count C^1..C`) :

| Fusion | Date (UTC) | Commits apportés | Fichiers `site/` | Résultat observé |
|---|---|---|---|---|
| b08e166 (PR #154, site) | 08/12 21:02 | 9 | 45 | publié (premier déploiement, à la création du projet ou avant le réglage vide) |
| 4777363, cd1acec | 08/12 23:38 (09/12 00:38 à Paris) | 6, 2 | 0 | début des « skipped » (« depuis le 09/12 ») |
| 94c5975, ddccd98, ef7e25a, 0547fb7 | 09/12 | 4, 4, 6, 4 | 0 | skipped |
| **e0dbcaf (PR #161)** | 09/12 19:12 | **22** | 0 | **publié** : 22 ≥ 20, filtre ignoré |
| 21db251, 7f1fac8, cd9145b | 09/12 | 2, 6, 9 | 0 | skipped |
| 322754a (PR #165) | 09/12 22:48 | 3 | **1** | skipped alors que `site/` change : le filtre n'inclut rien, pas même `site/` |
| 843cdd3 (PR #166) | 10/12 | 18 | 0 | skipped (18 < 20) |
| d242db2, 512156d (PR #167, site) | 10/12 | 2, 5 | 0, 14 | skipped ; publié par « Retry » (le site en ligne est identique octet pour octet à `develop:site/` le 10/12) |

Le seul push publié automatiquement après le premier est exactement celui qui dépasse le seuil de 20 commits. Rien d'autre ne le distingue (même auteur, même forme de message, aucun fichier `site/`). **Conclusion : la liste d'inclusion des build watch paths est vide.** À confirmer par le porteur (étape 1 ci-dessous) ; preuve formelle facultative via l'API (`skip_reason: "path_config"`).

## Options

### (a) Corriger la cause : mettre `site/*` dans les build watch paths
Dans Cloudflare : Settings > Build > Build watch paths, Include = `site/*` (le `*` couvre aussi les sous-dossiers : `site/img/…`, `site/css/…`), Exclude vide.
- **Simplicité** : un champ à remplir, aucun code, aucun secret.
- **Sécurité** : rien de nouveau (aucun jeton, aucune URL secrète).
- **Double déploiement** : aucun risque, un seul mécanisme.
- **Bonus** : les fusions qui ne touchent que l'appli ne déclenchent plus de build du site (aujourd'hui elles seraient toutes construites avec `*`), donc moins de builds consommés et un historique Cloudflare lisible. Seule exception : un push de 20 commits ou plus construit quand même (sans effet : même contenu).
- **Limite** : si le réglage est de nouveau vidé (fausse manœuvre dans le tableau de bord), le problème revient en silence. D'où la vérification automatique ci-dessous.

### (b) Deploy hook appelé par GitHub Actions
Workflow sur push `develop` touchant `site/**` qui fait un `POST` sur l'URL du hook (secret GitHub `CLOUDFLARE_DEPLOY_HOOK_URL`).
- **Simplicité** : moyenne (hook à créer, secret à saisir, workflow).
- **Sécurité** : l'URL suffit à lancer un build, sans autre authentification (doc Cloudflare) ; à traiter comme un secret, à recréer en cas de fuite. Dégât maximal en cas de fuite : des builds en trop du même contenu (pas de modification du site).
- **Double déploiement** : **oui**, tant que l'intégration Git déploie aussi. Il faudrait couper les déploiements automatiques de production ; la doc ne dit pas si un hook fonctionne alors (à tester). Et le hook construit le dernier commit de la branche : si le vrai problème est le filtre de chemins, rien ne garantit que le hook l'ignore (non documenté).
- **Utilité** : contournement si (a) ne suffit pas.

### (c) Direct Upload par `wrangler pages deploy` dans GitHub Actions
- **Simplicité** : la plus lourde (jeton API, identifiant de compte, action wrangler, Node), et il faut couper les déploiements automatiques de l'intégration Git (un projet relié à Git accepte aussi `wrangler pages deploy`, mais on ne peut pas transformer un projet Direct Upload en projet Git ensuite).
- **Sécurité** : jeton API Cloudflare « Account > Cloudflare Pages > Edit » en secret GitHub ; il peut **remplacer le contenu du site** (ou d'autres projets Pages du compte) : le plus sensible des trois.
- **Double déploiement** : oui si l'intégration Git reste active.
- **Avantage** : publication entièrement maîtrisée par la CI (traçable dans GitHub). Disproportionné pour un site statique de six pages.

## Recommandation
**Option (a)** (`site/*` dans Include), **plus un workflow de vérification sans secret** qui, après chaque push `develop` touchant `site/**`, compare le site en ligne aux fichiers du commit et échoue (notification GitHub au porteur) si la publication n'a pas eu lieu en 10 minutes. On garde ainsi un seul mécanisme de déploiement (pas de double déploiement, aucun secret) et la panne ne peut plus rester silencieuse. Option (b) en réserve si (a) ne règle pas le problème (YAML en annexe).

Vérifié le 10/12/2026 : Cloudflare sert les fichiers **tels quels** (`/`, `/confidentialite`, `/aide`, `/mentions-legales` et `css/site.css` ont la même empreinte SHA-256 que `develop:site/…`). `/index.html` répond 308 vers `/`, `/x.html` vers `/x` : le script suit les redirections.

### Workflow proposé : `.github/workflows/site-verification.yml` (version de l'étude)
> **Implémenté le 10/12/2026** avec quelques ajustements par rapport au YAML ci-dessous (qui reste pour mémoire) : la comparaison est dans `scripts/verify-site.sh` (testable en local) ; `actions/checkout` épinglé par SHA (v7.0.1) avec `persist-credentials: false` ; `404.html` vérifié avec le statut 404 attendu et chaque autre fichier avec le statut 200 ; `*/index.html` servi sur `…/` ; le workflow se déclenche aussi quand le script ou le workflow change ; avertissement si lancé à la main hors de `develop` ; liste des fichiers en écart et marche à suivre dans le résumé du run. Voir « Réalisation » plus bas.
```yaml
# Vérification de la publication du site (ticket 122) : après chaque push sur develop qui touche site/, attend que
# https://kerozen.pages.dev serve exactement les fichiers du commit (Cloudflare Pages, intégration Git, branche de
# production develop). Échoue après 10 min sinon : déploiement « skipped », en échec ou bloqué. Aucun secret,
# lecture seule. Ne déploie rien. Voir docs/deploiement.md, section « Site Kerozen ».
name: Site publié

on:
  push:
    branches: [develop]
    paths: ["site/**"]
  # Contrôle à la demande (Actions > Site publié > Run workflow), par exemple après un « Retry deployment ».
  workflow_dispatch:

permissions:
  contents: read

# Un push plus récent rend la vérification précédente sans objet (le site doit alors refléter le nouveau commit).
concurrency:
  group: site-verification
  cancel-in-progress: true

jobs:
  verify:
    name: Site en ligne = commit
    runs-on: ubuntu-latest
    timeout-minutes: 15
    steps:
      - name: Récupérer le code
        uses: actions/checkout@v7

      - name: Comparer kerozen.pages.dev au commit
        env:
          SITE_URL: https://kerozen.pages.dev
          MAX_WAIT_SECONDS: "600"
        run: |
          set -euo pipefail
          # Fichiers servis tels quels : tout site/ sauf _headers et _redirects (lus par Cloudflare, non servis).
          mapfile -t files < <(git ls-files site | grep -vE '^site/_(headers|redirects)$')
          url_of() {
            local p="${1#site/}"
            case "$p" in
              index.html) echo "$SITE_URL/" ;;
              404.html)   echo "" ;;                      # vérifié à part (adresse inconnue)
              *.html)     echo "$SITE_URL/${p%.html}" ;;  # adresses sans .html (308 sinon)
              *)          echo "$SITE_URL/$p" ;;
            esac
          }
          check_all() {
            local bad=0 f url got want
            for f in "${files[@]}"; do
              want="$(sha256sum "$f" | cut -d' ' -f1)"
              if [ "$f" = "site/404.html" ]; then
                url="$SITE_URL/verification-ticket-122-inexistante"
                got="$(curl -sSL --max-time 20 "$url?v=$GITHUB_SHA" | sha256sum | cut -d' ' -f1)" || got=erreur
              else
                url="$(url_of "$f")"
                got="$(curl -fsSL --max-time 20 "$url?v=$GITHUB_SHA" | sha256sum | cut -d' ' -f1)" || got=erreur
              fi
              if [ "$got" != "$want" ]; then
                echo "  différent : $f ($url)"
                bad=$((bad + 1))
              fi
            done
            return "$bad"
          }
          start=$(date +%s)
          while true; do
            if check_all; then
              echo "Site à jour : ${#files[@]} fichiers identiques au commit ${GITHUB_SHA::7}." | tee -a "$GITHUB_STEP_SUMMARY"
              exit 0
            fi
            if [ $(( $(date +%s) - start )) -ge "$MAX_WAIT_SECONDS" ]; then
              {
                echo "Le site en ligne ne correspond pas au commit ${GITHUB_SHA::7} après ${MAX_WAIT_SECONDS} s."
                echo "Ouvrir Cloudflare > Workers & Pages > kerozen > Deployments : déploiement « skipped » ou en échec ?"
                echo "Contournement immédiat : « Retry deployment » sur la ligne du commit, puis relancer ce workflow."
              } | tee -a "$GITHUB_STEP_SUMMARY"
              exit 1
            fi
            echo "Pas encore à jour, nouvel essai dans 30 s."
            sleep 30
          done
```
Notes :
- Le paramètre `?v=<sha>` évite une réponse en cache intermédiaire ; Cloudflare Pages sert le même fichier quelle que soit la requête.
- Les images (`site/img/*`, cache 7 jours) sont comparées aussi : Pages invalide son cache à chaque déploiement. Si cela s'avérait instable, limiter la liste à `*.html` et `css/*`.
- Le workflow tourne aussi sur une PR fusionnée qui ne change que `site/` alors que la CI saute la construction de l'appli : c'est voulu, les deux sont indépendants.

### Annexe — option (b), si (a) ne suffit pas (non recommandé en premier)
```yaml
name: Site, déclenchement Cloudflare
on:
  push:
    branches: [develop]
    paths: ["site/**"]
permissions: {}
concurrency:
  group: site-deploy-hook
  cancel-in-progress: true
jobs:
  hook:
    runs-on: ubuntu-latest
    timeout-minutes: 5
    steps:
      - name: Appeler le deploy hook Cloudflare Pages
        env:
          HOOK_URL: ${{ secrets.CLOUDFLARE_DEPLOY_HOOK_URL }}
        run: |
          set -euo pipefail
          [ -n "$HOOK_URL" ] || { echo "Secret CLOUDFLARE_DEPLOY_HOOK_URL absent."; exit 1; }
          curl -fsS -X POST --max-time 30 -o /dev/null "$HOOK_URL"
          echo "Build demandé à Cloudflare." >> "$GITHUB_STEP_SUMMARY"
```
À coupler avec la désactivation des déploiements automatiques de production (sinon double build), après avoir vérifié qu'un hook fonctionne encore dans ce cas. Le workflow de vérification reste utile.

## Critères d'acceptation
- [x] CA1 — Le porteur a confirmé que l'Include des build watch paths était vide, puis l'a réglé sur `site/*` (Exclude vide) ; réglage noté dans `docs/deploiement.md`, section « Site Kerozen ». *(10/12/2026 : Include était vide ; réglé sur `site/*` par le chef de projet avec l'accord du porteur, Exclude vide, rien d'autre changé.)*
- [x] CA2 — Le prochain push sur `develop` qui touche `site/` apparaît dans Cloudflare comme « Production … Success » **sans** « Retry deployment » manuel. *(En attente de la prochaine modification de `site/`.)*
- [x] CA3 — Un push sur `develop` qui ne touche pas `site/` (et compte moins de 20 commits) apparaît « skipped » : comportement attendu, documenté. *(Documenté ; constat à faire, par exemple sur la fusion de ce ticket, qui ne touche pas `site/`.)*
- [x] CA4 — Le workflow `site-verification.yml` est créé tel que ci-dessus (ou ajusté en revue), sans secret, `permissions: contents: read` ; il passe au vert sur le push du CA2 et échoue (avec le message d'aide) si l'on simule un écart (par exemple lancement manuel pendant qu'une modification n'est pas encore publiée). *(Créé ; script testé en local le 10/12 : vert contre le site en ligne, échec avec message d'aide sur un fichier modifié et sur un fichier absent en ligne. Reste : vert sur un vrai push.)*
- [x] CA5 — `docs/deploiement.md` : nouvelle section « Site Kerozen » (publication par l'intégration Git, branche `develop`, build watch paths `site/*`, règle des 20 commits, workflow de vérification, que faire s'il échoue : « Retry deployment »), et rappel que pousser sur `develop` en touchant `site/` publie le site.
- [x] CA6 — Aucun secret, jeton ni URL de hook dans le dépôt.

## Réalisation (devops, 10/12/2026)
- Fichiers : `.github/workflows/site-verification.yml` (workflow « Site publié »), `scripts/verify-site.sh` (comparaison, exécutable), `docs/deploiement.md` (section « Site Kerozen »), `docs/site.md` (renvoi : l'option « lien avec le dépôt Git » est celle en place).
- Adresses : `index.html` → `/`, `x.html` → `/x`, `404.html` → adresse inexistante avec statut 404 attendu, autres fichiers tels quels (statut 200) ; `_headers` et `_redirects` exclus (non servis). Paramètre anti-cache `?v=<sha du commit>`. Pas d'`Accept-Encoding` : contenu brut comparé octet pour octet.
- Attente : essais toutes les 30 s pendant 600 s, `timeout-minutes: 15` ; un essai complet (47 fichiers) prend ~15-20 s.
- Validation : YAML analysé sans erreur (parseur `yaml` de Node, clés uniques) pour `site-verification.yml` et `ci.yml` ; `bash -n` sur le script. actionlint et shellcheck non disponibles sur le poste (à faire passer en revue si possible).
- Tests locaux (Git Bash, contre https://kerozen.pages.dev, develop 512156d en ligne) :
  - `MAX_WAIT_SECONDS=0 scripts/verify-site.sh` → « Site à jour : 47 fichiers identiques au commit 512156d (essai 1). », code 0 ;
  - ligne ajoutée à `site/aide.html`, `MAX_WAIT_SECONDS=20 RETRY_SECONDS=10` → 2 essais, « ÉCHEC … Fichiers en écart (1) : site/aide.html -> https://kerozen.pages.dev/aide (contenu différent) » + marche à suivre, code 1 ;
  - fichier `site/test-122.txt` ajouté (non publié) → « site/test-122.txt -> …/test-122.txt (HTTP 404, attendu 200) », code 1.
- `ci.yml` non modifié. Effet de la PR : elle touche `.github/` et `scripts/`, donc la CI construit toute l'appli (règle du ticket 118 : tout fichier hors `docs/`, `site/` et `*.md` racine) ; les PR « site seul » continuent de sauter la construction. La fusion déclenchera « Site publié » (chemins du script et du workflow) : premier contrôle réel, il doit passer au vert puisque le site est à jour ; elle ne publie rien (aucun fichier `site/`).

## Revue + QA (10/12/2026)
**Verdict : vert** pour la PR. CA1, CA5, CA6 vérifiés ; CA4 vérifié en local (le vert sur un vrai push reste à constater après fusion, avec CA2 et CA3).

Sécurité
- `permissions: contents: read` seul, aucun secret ni `secrets.*`, aucun jeton ni URL de hook dans le diff (CA6).
- `actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1` : `git ls-remote https://github.com/actions/checkout` donne ce SHA pour `refs/tags/v7` et `refs/tags/v7.0.1` (tag officiel). `persist-credentials: false`.
- Aucune expression `${{ … }}` dans les `run:` (seulement dans un `if:`) ; `GITHUB_REF_NAME` et `GITHUB_SHA` lus comme variables d'environnement, entre guillemets.
- Déclencheurs : push `develop` sur `site/**`, le script ou le workflow, plus `workflow_dispatch` ; `concurrency` avec annulation ; `timeout-minutes: 15` > 600 s + un tour (~15 s mesurés).

Script
- `set -euo pipefail`, `bash -n` OK, mode 100755 dans Git. YAML de `site-verification.yml` et `ci.yml` analysés sans erreur (`yaml` 2 de Node, clés uniques). shellcheck et actionlint absents du poste : non passés.
- Corrigé en revue (petits défauts) : (1) liste des fichiers par `git ls-files -z` : un nom accentué sortait entre guillemets avec échappements octaux (`core.quotePath`), le `sha256sum` aurait fait sortir le script ; (2) chemins encodés dans l'URL (espaces, accents) ; (3) paramètre anti-cache changé à chaque essai (`?v=<sha>-<essai>`), pour ne jamais relire une réponse mise en cache lors d'un essai précédent. Doc ajustée.
- Essais relancés (Git Bash, site en ligne = `develop` 512156d) :
  - `MAX_WAIT_SECONDS=0` → « Site à jour : 47 fichiers identiques… (essai 1) », code 0, ~15 s ;
  - ligne ajoutée à `site/aide.html` + fichier `site/été 122.txt` (ajout `git add -N`), `MAX_WAIT_SECONDS=15 RETRY_SECONDS=5` → ÉCHEC, 2 écarts : `/aide (contenu différent)` et `/%C3%A9t%C3%A9%20122.txt (HTTP 404, attendu 200)`, marche à suivre affichée, code 1 ;
  - `MAX_WAIT_SECONDS=20 RETRY_SECONDS=3` → 2 essais puis échec, code 1 ;
  - `SITE_URL` injoignable → 47 écarts « HTTP 000 », code 1 ;
  - modifications annulées (`git checkout`), copie de travail propre.
- Écart mineur accepté : lancé hors d'un dépôt Git, le script sort avec le code 128 de `git` (et non 1) ; sans effet en CI.

Docs : section « Site Kerozen » de `docs/deploiement.md` juste et en français simple (réglages, règle des 20 commits, marqueurs, que faire en cas d'échec) ; renvoi dans `docs/site.md` correct. Plan de test : `docs/tests.md` § 138.

## Ce que le porteur doit faire lui-même
1. **Constater le réglage** : Cloudflare > Workers & Pages > **kerozen** > **Settings** > **Build** > **Build watch paths**. Noter ce qui est affiché dans « Include paths » (probablement vide).
2. **Corriger** : cliquer sur **Edit** (Modifier) de « Build watch paths », écrire `site/*` dans **Include paths**, laisser **Exclude paths** vide, **Save**. (Si vous préférez construire à chaque push, mettez `*` à la place : cela marche aussi, avec plus de builds inutiles.)
3. **Ne rien changer d'autre** : branche de production `develop`, déploiements automatiques activés, previews « None », pas de deploy hook.
4. **Facultatif, pour une preuve formelle** : sur la page **Deployments**, ouvrir une ligne « skipped » et regarder si une raison est affichée (« path_config » / build watch paths). Sinon, ce n'est pas nécessaire : le prochain push le dira.
5. **Donner son accord** pour la PR du ticket 122 (workflow de vérification + doc) : sa fusion touche `.github/` et `docs/`, pas `site/` ; elle ne publie donc rien.
6. **Tester** : à la prochaine modification du site (ou une petite correction faite exprès, avec son accord, car elle sera publiée), vérifier dans Cloudflare la ligne « Production … Success » sans Retry, et dans GitHub > Actions le workflow « Site publié » au vert.
7. Uniquement si l'étape 6 échoue : prévenir l'équipe ; l'option (b) demandera de créer un deploy hook (Settings > Build > Add deploy hook, branche `develop`) et de coller son URL dans GitHub > Settings > Secrets and variables > Actions > **New repository secret** nommé `CLOUDFLARE_DEPLOY_HOOK_URL`. Ne jamais coller cette URL ailleurs (ticket, discussion, commit).

## Sources
- Cloudflare, Build watch paths : https://developers.cloudflare.com/pages/configuration/build-watch-paths/ (valeur par défaut `[*]`, `*` couvre les sous-dossiers, filtre ignoré à partir de 20 commits, 0 fichier ou 3000 fichiers)
- Cloudflare, GitHub integration : https://developers.cloudflare.com/pages/configuration/git-integration/github-integration/ (marqueurs `[CI Skip]`, `[CF-Pages-Skip]`…, pas de check GitHub quand un build est sauté)
- Cloudflare, Deploy hooks : https://developers.cloudflare.com/pages/configuration/deploy-hooks/
- Cloudflare, Direct Upload : https://developers.cloudflare.com/pages/get-started/direct-upload/
- Même symptôme, `skip_reason: "path_config"` avec `path_includes: []` : https://github.com/baizhiheizi/enjoy_player/pull/1080
- Déploiements automatiques coupés (« skipped » sans étapes) : https://github.com/CanCLID/yune/issues/27
- Liaison Git orpheline (aucune ligne au push) : https://community.cloudflare.com/t/pages-project-lost-git-integration-pushes-trigger-no-deployment/945951

## Constat après fusion (11/12/2026, chef de projet)

- **CA2** : la fusion de la PR #178 (`994fe6b`, qui touche `site/`) apparaît dans Cloudflare en « Production » avec la coche de succès, sans « Retry deployment » manuel.
- **CA3** : les fusions qui ne touchent pas `site/` (`32b9e1a`, `cb86701`, `d0abad6`, `34b95a7`, `4786e00`) apparaissent avec « No deployment available », comme attendu ; les branches de travail aussi (aperçus désactivés).
- **CA4** : le workflow « Site publié » est vert sur le push de `994fe6b` (run 48787507753) ; le site en ligne contient bien la nouvelle description.
