# BUG-095 — Replanifier : « La météo prévue change tes besoins » alors que c'est le profil qui a changé

- **Statut** : corrigé (01/12/2026, revue + QA du ticket 053, PR #62, avant merge)
- **Gravité** : mineure (texte trompeur ; comportement et données corrects)
- **Lié à** : ticket 053 (replanifier une séance « Pas démarrée »), ticket 023 (règle « horaires à recalculer »)

## Étapes
1. Enregistrer une séance de 4 h, météo **saisie à la main** (28 °C, 60 %), profil de transpiration « moyen », avec des horaires de prises.
2. La laisser passer (« Pas démarrée »).
3. Profil : transpiration « abondante ».
4. Historique › la séance › « Replanifier » › Demain 07:00 › Valider.

## Attendu
La confirmation « Recalculer les horaires ? » explique la vraie cause, ou reste neutre : aucune prévision n'a été demandée (météo manuelle).

## Obtenu
Confirmation demandée (normal : la règle du 023 recalcule avec le profil courant), mais avec le texte « La météo prévue pour ce nouveau départ change tes besoins. » Même texte quand la prévision est indisponible et que seule l'heure la plus chaude disparaît de l'entrée moteur.

Test : `SessionReplannerTest` › `Q-053-R4 a profile changed since saving changes the needs even with manual weather (BUG-095)` (aucun appel météo, confirmation demandée).

## Cause
`replan_reset_text` (`app/src/main/res/values/strings_replan.xml`) attribue tout changement des cibles à la météo, alors que `SessionReplanner` compare toute l'entrée moteur (météo **et** profil), comme le 023.

## Correction (revue + QA, 01/12/2026)
Texte neutre : « Pour ce nouveau départ, tes besoins changent (météo prévue, ou profil modifié depuis l'enregistrement de la séance). Ton ravito est conservé… ». Commentaire de `ScheduleResetDialog` mis à jour. Test `ReplanScreenTest` › `Q-053-S3`.
