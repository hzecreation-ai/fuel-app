# Ticket 039 — CI : accélérer le pipeline GitHub Actions

- **Statut** : en revue (PR #30, changements demandés par le tech lead puis appliqués)
- **Taille** : S
- **Branche** : `ci/acceleration-pipeline`
- **Réf.** : `.github/workflows/ci.yml`, `docs/deploiement.md` (section « Intégration continue »)

## Objectif
Ramener la durée de la CI des PR (10 à 15 min) à quelques minutes **sans retirer aucune vérification** : `spotlessCheck lint test assembleDebug` reste lancé sur chaque PR de code.

## Mesures avant (30/11/2026)
- Runs PR : 037 11 min 14 s, BUG-033 11 min 15 s, 035 14 min 52 s ; PR docs seules (034-035) 13 min 26 s.
- Run 46459330886 (PR 037) : configuration 2 min 04 s (téléchargement des dépendances), compilation + lint 5 min 15 s (dont ~3 min 20 s de lint), tests 2 min (app), assemblage 2 min 10 s (dex des bibliothèques), mise en place 11 s.
- Cause principale : le cache Gradle n'était jamais écrit (écriture réservée à `main`, sans push) → chaque run à froid ; jars Robolectric (~200 Mo) retéléchargés à chaque run.
- Détail : `docs/deploiement.md`.

## Réalisation
- CI sur push `develop` (en plus de `main`) ; cache Gradle écrit sur push `develop`/`main`, lu par les PR.
- Jars Robolectric : `actions/cache/restore` sur tous les runs, `actions/cache/save` seulement sur push, clé = version de Robolectric.
- Cache de configuration conservé si le secret facultatif `GRADLE_ENCRYPTION_KEY` existe (créé par le porteur).
- `paths-ignore` `docs/**` et `**.md` ; annulation des runs obsolètes limitée aux PR.
- Démon Kotlin plafonné à 2 Go, ParallelGC ; tests `:app` sur `cœurs / 2` JVM (1 à 4).
- Branche de type `ci/…` ajoutée à `docs/git-workflow.md`.

## Critères d'acceptation
- [x] CA1 : aucune vérification retirée — `spotlessCheck lint test assembleDebug` toujours lancé sur chaque PR de code ; même nombre de tests exécutés (654 dans `:app`, 0 échec en local).
- [ ] CA2 : le cache Gradle et le cache Robolectric sont écrits sur push `develop`/`main` (et seulement là), et restaurés par les PR suivantes (résumé « Gradle State Caching » : entrées restaurées > 0). À vérifier sur le premier run `develop` après merge puis sur la PR suivante.
- [ ] CA3 : gain mesuré après merge, consigné dans `docs/deploiement.md` (objectif : 4 à 6 min pour une PR qui ne touche que `:app`).
- [x] CA4 : build local vert (`spotlessCheck lint test assembleDebug`, JBR d'Android Studio).

## PR
- PR #30 `ci/acceleration-pipeline` → `develop`.
- Revue du tech lead : changements demandés (cache Robolectric restore/save sur push seulement avec clé par version, doc « Écrit par », ticket 039, ligne `ci/…` dans le workflow git, merge de `develop`) — appliqués.
