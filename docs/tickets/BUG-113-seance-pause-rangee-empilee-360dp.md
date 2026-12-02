# BUG-113 — Séance en pause sur 360 dp : la rangée Reprendre / Prises / Terminer s'empile à 100 % de police

- **Statut** : corrigé (ticket 067, 02/12/2026)
- **Gravité** : mineure (aucun risque de fausse manœuvre : « Terminer » reste à appui long ; seulement sur les téléphones de 360 dp de large, ou avec la taille d'affichage agrandie)
- **Lié à** : ticket 067 (PR #79, `AdaptiveRow` de `LiveSessionScreen.kt`), BUG-100, `docs/design/024-j-specs.md` §3.9 (« trois boutons de 56 dp, écart 8 »)
- **Constaté** : revue + QA du 067, 02/12/2026

## Étapes
1. Téléphone de 360 dp de large, police du système à 100 %.
2. Démarrer une séance, puis « Pause ».

Reproduit automatiquement : `LiveSessionJLayoutQaTest` › `paused - Reprendre, Prises, Terminer stay on one row at 100 percent` (ignoré, `@Ignore("BUG-113 …")`, à réactiver avec la correction).

## Attendu
§3.9 : en pause, la rangée du bas reste « Reprendre » (citron) / « Prises » / « Terminer », trois boutons de 56 dp sur **une** rangée, écart 8 dp, comme en séance (« Pause » / « Prises » / « Terminer » tient sur une rangée). L'empilement n'est prévu que pour la police agrandie (BUG-100).

## Obtenu
À 100 %, sur 360 dp, « Reprendre » (titleSmall + marges de 12 dp) est plus large que son tiers (≈ 104 dp) : `AdaptiveRow` empile les trois boutons en pleine largeur (capture du développeur `067-apres-pause-sombre-100.png`). Au passage en pause, « Prises » et « Terminer » descendent d'environ 130 dp : la mise en page saute. Le test échoue : `même rangée (haut) expected:<2311.0> but was:<2503.0>`.

Sur 384 dp (S25 à la taille d'affichage par défaut) et 411 dp, la rangée tient (test relancé à ces largeurs : vert). Avant le 067, la rangée restait d'un seul tenant (« Prises » était un bouton texte étroit).

## Pistes (à trancher)
- Parts inégales en pause (par ex. 1,3 / 0,85 / 1) ou part du bouton calculée sur sa largeur minimale tant que les deux autres tiennent ;
- réduction automatique du libellé (`autoSize` jusqu'à `labelLarge`) avant d'empiler ;
- marges intérieures horizontales réduites à 8 dp dans cette rangée.

## Décision (chef de projet, délégation du porteur, 02/12/2026)
La rangée du bas reste sur une ligne en pause comme en marche. Avant d'empiler, la largeur est répartie selon le contenu : le bouton dont le mot le plus large ne tient pas prend la place qu'il lui faut, les autres se partagent le reste (chacun ≥ 48 dp). On n'empile qu'en dernier recours (police très agrandie). « Prises » et « Terminer » ne changent pas de ligne au passage en pause à 100 % sur 360 dp.

## Correction
- `RowSplit` (objet pur dans `LiveSessionScreen.kt`) : parts selon les poids ; une cellule plus étroite que la largeur minimale de son bouton (plus long mot + marges, portée à 48 dp) est fixée à ce minimum, et le reste est partagé entre les autres ; empilement seulement si la somme des minimums dépasse la place. `AdaptiveRow` s'en sert (rangée du bas et rangée « Démarrer / Prises »).
- Tests : `RowSplitTest` (JVM) ; `LiveSessionJQaTest` › `paused - Reprendre, Prises, Terminer stay on one row at 100 percent` réactivé et vert ; le test à 200 % de BUG-100 reste vert (empilement).
- Captures de pause régénérées (`docs/captures/067-apres-pause-*.png`).
