# BUG-123 — Historique (liste) : pastille « Interrompue » coupée à 200 %, flèche pâle sur la mini-jauge « Non prévu »

- **Statut** : corrigé (071, 02/12/2026)
- **Gravité** : mineure (lisibilité, pas de perte de donnée, pas de risque santé)
- **Lié à** : 071 (CA7, D2, D4), kit `StatusPill`, `GaugeState.Empty`
- **Trouvé par** : revue + QA du 071 (02/12/2026), `HistoryJQaTest`

## 1. Pastille « Interrompue » coupée au milieu du mot
### Étapes
1. Police du téléphone à 200 %, écran de 360 dp.
2. Historique avec une séance interrompue (`SessionStatus.ABANDONED`).

### Attendu
« Interrompue » écrit en entier (le kit `StatusPill` promet « jamais tronquée »).

### Obtenu
La pastille s'écrit « Interrompu » puis « e » sur la ligne suivante (test `list at 200 percent keeps the interrupted pill whole`, ignoré avec la référence de ce bug) :
```
liste, séance interrompue, textes abîmés à 200 % :
« Interrompue » : coupé « Interrompu|e »
```
La colonne centrale de la ligne (entre le jour et le chevron) est trop étroite à 200 % pour ce mot seul. « Pas démarrée » et « Terminée » passent.

### Pistes (au développeur)
Laisser la pastille d'état sortir de la colonne centrale à grande police (sous le jour, pleine largeur de la ligne), ou masquer la colonne du jour au-delà de 130 % (comme les jauges qui passent en ligne).

## 2. Mini-jauge d'une séance sans glucides prévus : flèche « en dessous » à peine visible
### Étapes
1. Séance terminée avec un plan sans glucides (boisson d'eau seule ou prises sans glucides) : glucides prévus 0, réalisés 0.
2. Ouvrir l'historique.

### Attendu (D2, D4)
« Non prévu » = état `Empty` : piste seule, **sans flèche** (le kit `ShapeGauge` et `NutrientBadge` n'affichent pas d'icône pour `Empty`).

### Obtenu
`CarbsLine` (HistoryScreens.kt) dessine toujours `state.iconRes()` ; pour `Empty` c'est la flèche « en dessous » (`ic_gauge_below`), teinte `gaugeFillText` sur `gaugeTrack` : blanc sur #E3E6E0 en clair, encre sur #2A3037 en sombre (contraste ≈ 1,3:1), donc une flèche vers le bas presque invisible, qui suggère en plus « de moins » alors que rien n'était prévu. Vu sur une capture de QA (ligne « 0 / 0 g de glucides »).

### Correctif attendu
Pas d'icône pour `GaugeState.Empty` dans la mini-jauge (comme le kit).

## Correction (02/12/2026)
- Au-delà de 130 % de police, la pastille d'état sort de la colonne centrale et passe sous la ligne, sur toute sa largeur (`HistoryRow`, `HistoryScreens.kt`).
- Mini-jauge : aucune icône pour `GaugeState.Empty` (« Non prévu »), piste seule comme dans le kit.
- Test `list at 200 percent keeps the interrupted pill whole` (`HistoryJQaTest`) réactivé, vert.
