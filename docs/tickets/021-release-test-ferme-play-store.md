# Ticket 021 — Build signé et test fermé Play Store

- **Statut** : en cours — partie technique fusionnée dans develop (PR #136, 04/12/2026) ; publication Play Store mise de côté par le porteur (07/12/2026), actions de compte réservées au porteur — statut précédent : en cours — partie technique en revue (branche `feature/021-release-kerozen`) ; actions de compte réservées au porteur
- **Taille** : M
- **Dépendances** : 020 ; nom de l'appli et package définitifs (D4 : « Kerozen », `com.hze.kerozen`, porteur 04/12/2026)
- **Réf.** : architecture §10 et §12 ; ENF-4, ENF-12, H3, Q3

## User stories couvertes
Livraison du MVP (Q3 : test fermé puis public).

## Critères d'acceptation
- [ ] Workflow `release.yml` (déclenchement manuel) produisant un AAB signé avec la clé d'upload fournie par le porteur via les secrets GitHub ; Play App Signing activé.
- [x] `docs/deploiement.md` (agent devops) : procédure de build, signature et dépôt.
- [ ] Politique de confidentialité publiée (données locales ; seuls appels sortants : Open-Meteo et Intervals.icu ; suppression).
- [ ] Play Console renseignée par le porteur : Sécurité des données, déclaration du type de service de premier plan + vidéo, alarmes exactes, classification du contenu, public adulte.
- [ ] Piste **test fermé** ouverte ; si l'accès production est visé, ≥ 12 testeurs inscrits 14 jours consécutifs (règle des comptes développeur personnels récents).
- [ ] Aucune publication ni push sans accord explicite du porteur.


## Note du ticket 011 (25/11/2026, revue R4)
Politique de confidentialité et section « Sécurité des données » du Play Store :
- **Position approximative** : lue une seule fois au moment de « Récupérer la météo », après une explication et l'accord de l'utilisateur (`ACCESS_COARSE_LOCATION` seulement).
- Elle est **envoyée arrondie (~1 km) à Open-Meteo** (tiers, Suisse) pour la prévision, avec l'adresse IP inhérente à tout appel réseau, **puis oubliée** : jamais enregistrée, journalisée ni exportée.
- Seules la température, l'humidité et leur source sont gardées dans la séance.
- Play Console, « Sécurité des données » : position approximative « collectée » (transmise hors de l'appareil), éphémère (non stockée), facultative, pour une fonctionnalité de l'appli (météo), non partagée à des fins publicitaires.

### Note héritée (porteur, 28/11/2026)
- Logo Intervals.icu : utilisé dans l'appli pour l'usage personnel (ticket 022). **Avant toute publication**, vérifier ses conditions d'utilisation (marque) et le remplacer par un pictogramme original + texte si nécessaire.

## Réalisation (devops, 04/12/2026)
Branche `feature/021-release-kerozen` (depuis `docs/021-nom-kerozen`). Partie technique seulement : aucune clé, aucun secret, aucun envoi.

- [x] **Nom D4** : `applicationId = "com.hze.kerozen"`, `app_name` « Kerozen » (lanceur, À propos, notifications système), fichier d'export proposé `kerozen-export-AAAAMMJJ.json`, titre du README. Inchangés volontairement : `namespace` et packages `app.fuel`, classes `Fuel*`, thème `Theme.Fuel`, base `fuel.db`, DataStore, alias du coffre `fuel_secret_master_key`, format d'export `app.fuel.backup` (un export de « Fuel » s'importe donc dans Kerozen), actions et URI internes des rappels (`app.fuel.reminders.action.*`, `fuel://…`), tags de log. Aucun User-Agent n'est défini (Ktor par défaut) ; canaux de notification sans nom d'appli.
- [x] **Signature** : `signingConfigs.release` lu dans `KEROZEN_KEYSTORE_PATH`, `KEROZEN_KEYSTORE_PASSWORD`, `KEROZEN_KEY_ALIAS`, `KEROZEN_KEY_PASSWORD` (ou propriétés `kerozen.signing.*`), appliqué seulement si les 4 sont présentes ; erreur explicite si partielles. `.gitignore` couvre `*.jks`, `*.keystore`, `keystore.properties`.
- [x] **Versions** : `kerozen.versionCode` / `kerozen.versionName` dans `gradle.properties`, surchargeables par `-P` ou par les entrées du workflow, validées à la configuration. Règle écrite dans `docs/deploiement.md` (« Versions »). R8 laissé désactivé (point à trancher).
- [x] **Workflow** `.github/workflows/release.yml` : `workflow_dispatch` (entrées `version_code`, `version_name`), keystore décodé depuis `KEROZEN_UPLOAD_KEYSTORE_BASE64`, `spotlessCheck lint test :app:bundleRelease`, vérification de la signature, AAB publié en artefact (30 jours). Aucun envoi vers le Play Store.
- [x] **Documentation** : `docs/deploiement.md`, section « Publication (ticket 021) » (clé d'upload, base64, secrets, workflow, Play Console, Play App Signing, 12 testeurs / 14 jours, passage Fuel → Kerozen par export / import, actions réservées au porteur, points à trancher).
- [x] **Vérifié en local** : suite complète verte ; `:app:bundleRelease` sans clé (AAB non signé) et avec une clé jetable hors dépôt, supprimée ensuite (AAB signé, `com.hze.kerozen`).
- [ ] Reste au porteur : critère 1 (secrets, premier run, Play App Signing), critères 3 à 5 (voir la liste ordonnée dans `docs/deploiement.md`).

## Revue + QA (04/12/2026)
Branche locale `feature/021-release-kerozen` (439f687) contre `origin/docs/021-nom-kerozen`. Détail : `docs/tests.md` §100.

**Verdict : favorable** pour la partie technique (aucun bug bloquant, aucun BUG-193 à 195 ouvert). Le critère 1 (workflow et Play App Signing) ne sera coché qu'après le premier run avec les secrets du porteur.

- **Renommage** : tout ce que l'utilisateur voit dit « Kerozen » (lanceur, À propos, notifications : aucune ressource ne cite « Fuel ») ; base `fuel.db`, DataStore, alias du coffre et format `app.fuel.backup` inchangés, `:data` non touché ; un vrai export de « Fuel » (ressource 017) est accepté (`KerozenRenameQaTest`). Aucun code ne fige l'identifiant (intents en `packageName`).
- **Signature et versions** : sans clé, build local et `:app:bundleRelease` verts (AAB non signé) ; signature partielle et versions invalides : échec clair à la configuration ; clé jetable (scratchpad, supprimée) avec `-P` 7 / 0.2.0 : « jar verified », empreinte = keystore, manifeste `com.hze.kerozen` 7 / 0.2.0.
- **`release.yml`** : relu ligne à ligne, conforme (manuel seul, `contents: read`, entrées validées via `env` — validation rejouée en bash —, aucun secret affiché, keystore dans `$RUNNER_TEMP` supprimé en `always()`, cache en lecture seule sans cache de configuration, contrôle « jar verified », artefact 30 jours, aucun envoi Play). Durcissements possibles au choix (branche de lancement, tolérance au `\r` du secret) : §100.1.
- **Debug à côté de la version Play** (décision du porteur du 04/12/2026, appliquée par la QA) : `applicationIdSuffix = ".debug"` (`com.hze.kerozen.debug`), nom « Kerozen dev » (`app/src/debug/res/values/strings.xml`), documenté dans `docs/deploiement.md` (deux applis, données séparées) ; `KerozenNameQaTest` (debug), APK debug vérifié par `aapt2` (`com.hze.kerozen.debug`, « Kerozen dev »), AAB release toujours `com.hze.kerozen` « Kerozen » ; `scripts/cold-start.sh` visait encore `app.fuel` par défaut, corrigé.
- **Corrigé dans `docs/deploiement.md`** : `gh secret set` en PowerShell (pas de `<`), suppression du `.b64` en PowerShell, *Run workflow* disponible seulement une fois `release.yml` sur `main`. Base64 PowerShell vérifié identique à `base64 -w 0`.
- **Tests ajoutés** : `app/src/test/kotlin/app/fuel/KerozenNameQaTest.kt`, `data/src/test/kotlin/app/fuel/data/backup/KerozenRenameQaTest.kt`.
- **Non vérifiable ici** : le workflow réel (secrets du porteur, et lancement possible seulement depuis `main`), la saisie masquée de `gh secret set` sous Git Bash, la Play Console ; sur le S25 : « Kerozen dev » installé à côté de « Fuel », reprise des données par export / import.
- **Build** : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert (2 098 tests `:app`, 0 échec) ; `:app:bundleRelease` sans clé vert.
