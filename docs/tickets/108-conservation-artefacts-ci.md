# Ticket 108 — Conserver les artefacts de la CI 7 jours

- **Statut** : en revue — décision du porteur (07/12/2026)
- **Taille** : XS
- **Agent** : devops
- **Dépendances** : aucune

## Contexte
Le 07/12/2026, la CI de la PR #141 a échoué sur ses deux dernières étapes (« Publier l'APK debug », « Publier les rapports (lint, tests) ») : *Artifact storage quota has been hit*. Les vérifications, les tests et la release minifiée étaient verts.

Cause : les artefacts de `ci.yml` sont gardés 90 jours (valeur par défaut de GitHub). Depuis le début du projet, 464 artefacts s'étaient accumulés (≈ 3,6 Go), surtout des APK debug et des rapports de PR déjà fusionnées. Avec l'accord du porteur, ils ont été supprimés le 07/12/2026.

## Besoin
Que le quota ne soit plus atteint, sans perdre ce qui sert : l'APK debug et les rapports d'une PR ne servent que pendant sa revue.

## Critères d'acceptation
- [x] CA1 : dans `.github/workflows/ci.yml`, les deux envois (`app-debug-apk`, `rapports`) ont `retention-days: 7`.
- [x] CA2 : `release.yml` est inchangé pour l'AAB (30 jours) et le mapping (90 jours, utile pour lire les plantages) ; les rapports de release (`rapports-release`) passent à 14 jours.
- [x] CA3 : `docs/deploiement.md` indique la durée de conservation de chaque artefact et la conduite à tenir si le quota est atteint (supprimer les artefacts des PR fusionnées, puis relancer la CI ; GitHub peut mettre quelques heures à recalculer le quota).
- [ ] CA4 : la CI de la PR du ticket est verte, artefacts compris, et leur page GitHub montre l'expiration à 7 jours.
- [x] CA5 (décision du porteur, 07/12/2026) : les deux étapes « Publier … » de `ci.yml` ont `continue-on-error: true` ; un envoi refusé pour quota ne rend plus la CI rouge. `release.yml` reste bloquant (l’AAB et le mapping sont indispensables).

## Réalisation
- `ci.yml` : `retention-days: 7` sur `app-debug-apk` et `rapports`.
- `release.yml` : `retention-days: 14` sur `rapports-release` ; AAB (30 jours) et mapping (90 jours) inchangés.
- `docs/deploiement.md` : nouvelle section « Artefacts : durée de conservation et quota » (tableau des durées, procédure en cas de quota atteint : lister, supprimer les artefacts des PR fusionnées via `DELETE /repos/{owner}/{repo}/actions/artifacts/{id}`, relancer ; quota recalculé toutes les 6 à 12 h).
- Vérification : les deux workflows relus par un parseur YAML (SnakeYAML) ; durées lues : 7, 7, 30, 90, 14.
- CA4 à vérifier sur la PR (CI verte, expiration à 7 jours affichée sur la page des artefacts).
