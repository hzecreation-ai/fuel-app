# Workflow git du projet

Inspiré de **Git Flow** (branches `main` / `develop` / `feature` / `release` / `hotfix`), adapté à une petite équipe d'agents. S'applique même en usage personnel.

## Branches
| Branche | Rôle | Qui y écrit |
|---|---|---|
| `main` | **Production** : uniquement des versions livrées, chacune taguée `vX.Y.Z` | merge depuis `release/*` ou `hotfix/*`, par le tech lead, après accord du porteur |
| `develop` | **Intégration de la prochaine version** : toujours compilable et verte | merge des PR `feature/*` validées par le tech lead |
| `feature/NNN-titre` | Un ticket = une branche, créée depuis `develop` | le développeur du ticket |
| `fix/BUG-NNN-titre` | Correction d'un bug trouvé sur `develop` | développeur |
| `ci/titre` | Infra CI / build (workflow, réglages Gradle), créée depuis `develop` ; même cycle de PR qu'une feature | devops |
| `release/X.Y.Z` | Stabilisation d'une version (numéro, notes de version, derniers correctifs) | tech lead / devops |
| `hotfix/X.Y.Z` | Correctif urgent sur la production, depuis `main` | développeur, puis merge dans `main` **et** `develop` |
| `archive/design-avant-024` | **Archive figée** de l'appli avant la refonte visuelle du 024 (develop au 01/12/2026, commit `1ec784c`), à la demande du porteur. Jamais fusionnée ; pour retrouver l'ancien design : `git checkout archive/design-avant-024`. | personne |

## Cycle d'un ticket
1. **Début** : `git switch develop && git switch -c feature/NNN-titre` ; ticket → « en cours ».
2. **Développement + tests** sur la branche ; commits petits et clairs (voir conventions).
3. **Revue + QA** (relecteur, qa) sur la branche ; corrections sur la même branche.
4. **Mise à jour** : intégrer le dernier `develop` (rebase de la branche, ou merge de `develop` dedans) ; vérifications complètes vertes (`spotlessCheck lint test assembleDebug`).
5. **Pull request** `feature/NNN-titre` → `develop` : description (ticket, ce qui change, résultats de tests, captures, risques).
6. **Revue du tech lead** : architecture, qualité, tests, CI verte, critères d'acceptation cochés, docs à jour. Il **approuve** ou **demande des changements**.
7. **Merge** dans `develop` (merge `--no-ff` pour garder la trace du ticket), suppression de la branche, ticket → « terminé ».

## Livraison d'une version
1. `release/X.Y.Z` depuis `develop` : numéro de version (versionCode/versionName), notes de version (`CHANGELOG.md`), derniers correctifs uniquement.
2. Tests complets + essai sur appareil réel.
3. **Accord du porteur**, puis merge dans `main` + **tag `vX.Y.Z`**, puis merge retour dans `develop`.
4. Build release signé (le porteur garde la clé de signature) et diffusion.

## Conventions
- Commits : `type(portée): résumé` en français — types `feat`, `fix`, `test`, `docs`, `refactor`, `build`, `ci`, `chore` ; référence du ticket dans le corps (`Ticket : 014`).
- Versions : SemVer `MAJEUR.MINEUR.CORRECTIF` (MVP = `1.0.0` ; versions de test `0.x`).
- Jamais de commit direct sur `main` ni `develop` ; jamais de secret dans un commit ; pas de push forcé sur `main`/`develop`.
- Une PR = un ticket ; pas de PR rouge en CI.
- Aucune mention d'assistant IA (co-auteur, signature, « généré par ») dans les commits, les PR ni les fichiers versionnés.

## Dépôt distant et PR
- **Recommandé** : dépôt GitHub **privé** (le porteur le crée et en reste propriétaire) → vraies pull requests, CI GitHub Actions déjà prête (`.github/workflows/ci.yml`), protection des branches `main` et `develop`.
- En attendant : PR « locales » — la branche est revue par le tech lead (diff `develop...feature/…`), sa décision est consignée dans le ticket (section « PR »), puis merge local.
- Aucun push ni création de dépôt sans l'accord explicite du porteur.
