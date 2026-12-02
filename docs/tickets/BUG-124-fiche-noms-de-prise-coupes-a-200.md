# BUG-124 — Fiche d'une séance : noms de prise coupés au milieu d'un mot à 200 %

- **Statut** : corrigé (071, 02/12/2026)
- **Gravité** : moyenne (lisibilité de la liste des prises à grande police ; pas de perte de donnée)
- **Lié à** : 071 (CA7, règle « police 200 % sur 360 dp : aucun mot coupé »), kit `SegmentedItem` (seuil de 96 dp)
- **Régression** : oui, introduite par le 071 (l'ancienne ligne de prise n'avait pas de colonne d'heure à gauche)
- **Trouvé par** : revue + QA du 071 (02/12/2026), `HistoryJQaTest`

## Étapes
1. Police du téléphone à 200 %, écran de 360 dp.
2. Ouvrir la fiche d'une séance terminée dont une prise **n'est pas** marquée « Pris » et s'appelle « Barre amande » (nom courant, deux mots).

## Attendu
Le nom de la prise s'écrit en entier, retour à la ligne entre les mots seulement.

## Obtenu
Test `record at 200 percent keeps a two word intake name whole` (ignoré avec la référence de ce bug) :
```
fiche, prise au nom long, textes abîmés à 200 % :
« Barre amande » : coupé « Barre amand|e »   (× 3, une par prise « Marquer pris »)
```
Avec un nom de 40 caractères (« Purée de patate douce et sel de Guérande »), chaque mot passe sur sa ligne et « Guérande » est coupé (« Guéra|nde »).

## Cause
`IntakeRow` passe l'heure en `figureDay` dans `leading` et la pastille « Marquer pris » dans `trailing` de `SegmentedItem`. Le kit ne fait passer la fin sous le titre que s'il reste moins de 96 dp au texte : à 200 %, 96 dp ne contiennent même pas « amande » en `titleSmall`.

## Pistes (au développeur ; le choix kit / écran est à trancher)
- Écran : à grande police (≥ 130 %), mettre la pastille sous le titre (pleine largeur) et/ou l'heure au-dessus du nom.
- Kit : seuil de passage de la fin sous le titre proportionnel à l'échelle de police (ou mesuré sur le mot le plus long, comme `ActionPair`).

## Correction (02/12/2026)
Correction du kit reprise à l'identique de la QA du 065 (commit 74d7451) : `SegmentRow` garde au texte au moins la largeur de son mot le plus long, sinon la pastille « Marquer pris » passe sous le nom. Test `record at 200 percent keeps a two word intake name whole` (`HistoryJQaTest`) réactivé, vert ; capture `071-apres-fiche-prises-200-*.png`.
