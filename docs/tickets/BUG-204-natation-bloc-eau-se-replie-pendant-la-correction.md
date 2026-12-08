# BUG-204 — Natation : le bloc « Conditions de l'eau » se replie pendant la correction d'une température hors bornes

- **Statut** : corrigé (développeur, 08/12/2026) — ouvert par la revue + QA du 084-e
- **Gravité** : mineure (aucune donnée perdue ni calcul faux ; le champ disparaît sous le doigt et le clavier se ferme, il faut rouvrir le bloc pour finir la saisie). Invisible sur téléphone tant que la natation est masquée (D6).
- **Ticket lié** : 084-e (CA2 ; maquette 084-a § 1, écran 4 : « le bloc reste déplié tant qu'une erreur existe »)
- **Trouvé sur** : branche `feature/084-e-natation-saisie`, commit `68a92ba`

## Étapes
1. Séance de natation (formulaire ouvert avec le sport fixé). Déplier « Conditions de l'eau », saisir 45 dans « Température de l'eau ».
2. Replier le bloc (en-tête « Réglage de l'eau »), puis « Calculer » : le moteur refuse (`WATER_TEMPERATURE_OUT_OF_RANGE`), le bloc s'ouvre de force avec le message sous le champ.
3. Corriger la valeur : effacer et taper « 2 » (pour 24).

## Attendu
Le bloc reste déplié et le champ garde le focus jusqu'à la fin de la saisie.

## Obtenu
Dès le premier caractère, le bloc se replie : le champ disparaît (« Eau de 2 °C, sans combinaison »), le clavier se ferme.

Cause : le bloc est déplié par `waterSettingsExpanded(requested, waterError)` (`feature/session/WaterSection.kt`, l. 140-141). L'ouverture forcée ne modifie pas `requested` (resté faux après le repli de l'étape 2) ; or `NewSessionViewModel.edit` efface `engineErrors` à chaque saisie, donc `waterError` repasse à faux et le bloc se replie. Même effet avec une saisie illisible (« tiède ») corrigée en une valeur lisible.

Test de reproduction : `app/src/test/kotlin/app/fuel/feature/session/SwimmingWaterBlockQaTest.kt` (`@Ignore("BUG-204 …")`, à réactiver avec la correction). Sans `@Ignore` :

```
SwimmingWaterBlockQaTest > correcting an out of range water temperature keeps the block unfolded (BUG-204) FAILED
    java.lang.AssertionError: Failed: assertExists.
    Reason: Expected exactly '1' node but could not find any node that satisfies:
    ((Text + InputText + EditableText contains 'Température de l'eau') && (SetText is defined))
```

## Piste (au développeur)
Mémoriser l'ouverture forcée : dans `WaterConditionsSection`, juste après `var requested by rememberSaveable { … }`, ajouter `LaunchedEffect(waterError) { if (waterError) requested = true }`. Essai de la QA (annulé ensuite) : `SwimmingWaterBlockQaTest` (sans `@Ignore`) et `SwimmingFormScreenTest` verts (7 tests). `waterSettingsExpanded` peut rester tel quel (il évite une image repliée avant l'effet).

## Correction (développeur, 08/12/2026)
`WaterSection.kt` : `LaunchedEffect(waterError) { if (waterError) requested = true }` juste après `requested` — l'ouverture forcée par une erreur est mémorisée, la saisie qui efface l'erreur ne replie plus le bloc. `@Ignore` retiré de `SwimmingWaterBlockQaTest`, désormais vert.
