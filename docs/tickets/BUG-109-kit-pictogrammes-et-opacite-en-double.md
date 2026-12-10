# BUG-109 — Kit J : pictogrammes et opacité « désactivé » en double entre 058, 059 et 060

- **Statut** : corrigé au ticket 080 (02/12/2026), en revue — constaté en revue + QA du ticket 058 (PR #75), 01/12/2026, en comparant les branches 059 et 060 (en revue en parallèle)
- **Gravité** : mineure (aucun effet visible aujourd'hui ; dette contraire à l'ADR 009 R2 et au §1.5 « icône… trait 2 » : deux dessins pour le même sens, un seul suivant la règle du trait)
- **Lié à** : tickets 058, 059, 060 ; ADR 009 (R2, J3) ; `docs/design/024-j-specs.md` §1.5 ; à traiter au second des trois tickets fusionné (ou au ticket de clôture 080)

## Étapes
Comparer `res/drawable` et les constantes des branches `feature/058-kit-actions-blocs-messages`, `feature/059-kit-formes-nutriments-jauges`, `feature/060-kit-choix-compteur-champs-semaine`.

## Attendu
Un seul pictogramme par sens dans le kit, au trait de 2 dp (§1.5), et une seule valeur d'opacité « désactivé » (38 %, §2) partagée par tous les composants.

## Obtenu
| Sens | 058 (trait 2 dp, dessin original) | Doublon |
|---|---|---|
| coche (dans la cible, prêt, option choisie) | `ic_kit_check` | `ic_choice_check` (060), `ic_gauge_in_target` (059) — tracés pleins repris de Material Icons |
| flèche haut (au-dessus) | `ic_kit_arrow_up` | `ic_gauge_above` (059) |
| flèche bas (sous la cible) | `ic_kit_arrow_down` | `ic_gauge_below` (059) |
| erreur | `ic_kit_error` | `ic_field_error` (060, « error_outline » de Material Icons) |

Opacité « désactivé » 38 % : `DISABLED_CONTENT_ALPHA` (058, `KitInternals.kt`) et `ChoiceGroupDefaults.DISABLED_ALPHA` (060).

Aucune collision de noms Kotlin entre les trois branches (vérifié) : la fusion compile, c'est un doublon de sens, pas une panne.

## Piste
Après fusion des trois tickets : 059 et 060 utilisent `ic_kit_check`, `ic_kit_arrow_up`, `ic_kit_arrow_down`, `ic_kit_error` et `DISABLED_CONTENT_ALPHA` ; supprimer les doublons. Mêmes sémantiques (icônes décoratives, libellé porté par le mot), donc tests inchangés.

## Correction (ticket 080, 02/12/2026)
- Doublons supprimés de `res/drawable` : `ic_choice_check`, `ic_gauge_in_target` → `ic_kit_check` ; `ic_gauge_above` → `ic_kit_arrow_up` ; `ic_gauge_below` → `ic_kit_arrow_down` ; `ic_field_error` → `ic_kit_error` (dessins originaux du 058, trait de 2 dp). Appels mis à jour : `ChoiceGroup`, `NutrientBadge`, `FuelTextField`, `FeedbackScreen` (symptômes), `ProductIconPicker`.
- Opacité « désactivé » : une seule constante, `DISABLED_CONTENT_ALPHA` (`KitInternals.kt`) ; retirées : `ChoiceGroupDefaults.DISABLED_ALPHA`, `FuelTextFieldDefaults.DISABLED_ALPHA`, `QuantityStepperDefaults.DISABLED_ALPHA` et la constante privée de `ProfileFormFields.kt`.
- Icônes décoratives (libellé porté par le mot) : tests inchangés, suite complète verte.
