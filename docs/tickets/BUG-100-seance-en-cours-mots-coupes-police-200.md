# BUG-100 — Séance en cours à 200 % de police : « Glucides », « Pause », « Terminer » coupés au milieu du mot

- **Statut** : en revue (corrigé au ticket 067, 02/12/2026) — constaté en revue + QA du ticket 057 (PR #70), le 01/12/2026 ; **déjà présent avant 057** (même constat avec la typographie Material par défaut)
- **Gravité** : moyenne (écran le plus critique, lu à l'effort ; seulement avec la police du téléphone agrandie)
- **Lié à** : ticket 067 (refonte de la séance en cours, 33 tailles en `sp` écrites en dur), ticket 057, ENF-11 (réduite) / R5 de l'ADR 009

## Étapes
1. Téléphone en 360 dp de large (ou 411 dp), police du système à 200 %.
2. Démarrer une séance (ex. 10 h, objectif 90 g/h, un gel), ouvrir « Séance en cours ».

Reproduit automatiquement : `ThemeJTextOverflowQaTest` › `live session at 200 percent keeps every text whole` (ignoré, `@Ignore("BUG-100 …")`, à réactiver au 067).

## Attendu
Aucun mot coupé au milieu (règle déjà appliquée par `FeedbackLabelsWrapQaTest` et `PlannedStepButtonsWrapQaTest`) : le libellé passe à la ligne entre deux mots, ou le texte se réduit, ou les boutons s'empilent.

## Obtenu
360 dp, 200 %, avec 057 :
- « Glucides » (barre de progression, `R.string.live_carbs`) : une lettre par ligne (« G|lucides » … « Glucide|s ») et dépasse sa boîte (71 px pour 67 px) ;
- « Pause » : « Paus|e » ; « Terminer » : « Termi|ner » ; « Maintiens 1 s » : « Maintien|s 1 s ».

411 dp, 200 % : « Gluci|des », « Termin|er ».

Avant 057 (typographie Material par défaut, même test) : mêmes défauts (« Gluc|ides », « Term|iner », « Paus|e »…). Ce n'est donc pas une régression de la nouvelle police.

## Piste
À traiter au 067, qui refait cet écran : colonne du libellé de la barre de progression trop étroite à 200 % (passer le libellé au-dessus de la barre), rangée Pause / Prises / Terminer qui s'empile ou réduit son texte (`autoSize`) quand un mot ne tient pas. Réactiver le test ignoré comme critère.

## Correction (ticket 067, 02/12/2026)
- Rangée Pause / Prises / Terminer et rangée Démarrer / Prises (mode « prête ») : mise en page adaptative (`AdaptiveRow` dans `LiveSessionScreen.kt`) ; si le plus long mot d'un bouton ne tient pas dans sa part, les boutons s'empilent en pleine largeur.
- Lignes de cumul (« Glucides », valeur, état) : `FlowRow`, la valeur et l'état passent à la ligne au lieu de serrer le libellé (068 refera ces lignes).
- Pastille d'état et nom de la séance, bandeau des rappels dégradés, « À prendre » et « +N en attente » : `FlowRow`.
- Chrono et compte à rebours : réduction automatique (78 → 56 sp, 70 → 48 sp) avec échelle de police plafonnée à 100 % pour ces seuls chiffres géants.
- Test réactivé : `ThemeJTextOverflowQaTest` › `live session at 200 percent keeps every text whole` (passe).
