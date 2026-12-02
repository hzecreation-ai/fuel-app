# BUG-163 — Boîtes : « Annuler la séance » et les recalculs qui écrasent des horaires retouchés ne sont pas en corail

- **Statut** : ouvert, décision du PO attendue (constaté en revue + QA du ticket 080, PR #113, 02/12/2026)
- **Gravité** : mineure (aucune action perdue ni déclenchée par erreur : chaque action garde sa boîte de confirmation ; seule la couleur ne suit pas la règle annoncée)
- **Lié à** : 080 (hypothèse 1, `DialogButtons`), BUG-152, BUG-112, 068 / BUG-155 (annuler une séance démarrée), 070 (horaires), `docs/tests.md` §78

## Constat
L'hypothèse 1 du 080 annonce : « Les suppressions, remplacements et déconnexion sont en corail (`destructive`), les autres en encre d'accent. » Le code met en corail : supprimer une prise, une séance, une fiche, un produit, importer (« Remplacer mes données »), effacer ce téléphone (deux étapes), déconnecter Intervals.icu. Restent en encre d'accent des actions qui effacent ou remplacent pourtant des données sans retour :

| Boîte | Action | Ce qui est perdu | Fichier |
|---|---|---|---|
| Séance en cours › « Annuler la séance ? » | « Annuler la séance » | le chrono et les prises notées (« seront effacés ») | `LiveSessionScreen.kt` `CancelDialog` |
| Horaires › « Recalculer les horaires ? » | « Recalculer » | les horaires retouchés à la main (« seront remplacés ») | `ScheduleScreens.kt` |
| Ravito › horaires retouchés | « Enregistrer et recalculer » | idem | `FuelingScreens.kt` |
| Modifier la séance / replanifier › horaires | « Mettre à jour » | idem | `SessionEditScreens.kt`, `ReplanPanel.kt` |

Ce n'est pas une régression : sur `develop`, ces actions n'étaient pas non plus en `Danger` (« Recalculer » était même un bouton plein citron). Les boîtes « Quitter sans enregistrer » restent volontairement de même poids (BUG-112) et ne sont pas visées ici.

## Étapes
1. Démarrer une séance, noter une prise, appuyer sur la croix : boîte « Annuler la séance ? ».
2. Horaires d'une séance retouchés à la main, puis « Recalculer ».

## Attendu
Une règle unique et lisible : toute action qui efface ou remplace des données sans retour en corail (comme « Remplacer mes données »), ou une règle écrite qui explique pourquoi ces quatre-là ne le sont pas.

## Obtenu
« Annuler la séance », « Recalculer », « Enregistrer et recalculer » et « Mettre à jour » s'affichent dans la même encre que « Continuer » ou « Annuler » (captures `024-dialogue-annuler-seance-*.png`).

## Piste
Décision du PO (métier : la séance annulée « redevient prévue », les horaires recalculés sont un plan, pas une saisie — on peut juger que ce n'est pas une perte). Si corail : `destructive = true` sur ces appels de `DialogButtons` (une ligne chacun) ; ajouter les paires dans `DialogButtonsAllDialogsQaTest.pairs` avec `danger = true`.
