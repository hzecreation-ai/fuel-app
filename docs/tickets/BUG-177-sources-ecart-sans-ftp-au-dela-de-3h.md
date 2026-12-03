# BUG-177 — `SOURCES.md` : « ne dépasse jamais la cible avec FTP de plus de 2 g/h » faux au-delà de 3 h

- **Statut** : corrigé (03/12/2026, intégration vague 3) : phrase de `engine/SOURCES.md` limitée à 1–3 h, cas au-delà de 3 h décrit
- **Gravité** : mineure (documentation d'une source ; aucune valeur dangereuse, cibles loin des plafonds)
- **Lié à** : 098 (seuils vélo sans FTP), CAL-2 CA4, R5

## Constat
`engine/SOURCES.md`, CAL-2, « Vélo sans capteur importé d'Intervals.icu », puce « Écart restant (voulu) » :
« la cible sans FTP ne dépasse jamais celle avec FTP de plus de 2 g/h (IF 0,60 à 2–3 h) et reste ≤ 80 g/h ».
La proposition du PO (fiche 098, § 1) le dit pour son tableau de 1 h à 3 h ; `SOURCES.md` le généralise (« jamais »).

## Étapes
Grille vélo, profil 70 kg, FTP 210 W (VI 1,0, intestin non entraîné) contre le même profil sans FTP, séance
importée d'Intervals.icu : IF 0,50 à 1,10 (pas 0,01) × 1 h à 6 h (pas 30 min), de bout en bout (pré-remplissage puis
calcul). Test : `CyclingWithoutFtpLevelQaTest` (`beyond 3 h …`, `up to 3 h …`).

## Attendu
L'affirmation de `SOURCES.md` vraie sur tout son domaine, ou bornée à celui où elle l'est.

## Obtenu
- **De 1 h à 3 h : vraie** en valeurs affichées (arrondies) ; écart brut maximal 2,475 g/h (IF 0,60, 3 h : 45 contre
  42,5, affiché 43). Maximum sans FTP jusqu'à 3 h : 80 g/h.
- **Au-delà de 3 h, fausse, du fait du 098** : IF 0,60 à 0,62 (« Facile » depuis le 098, « Très facile » avant) :
  IF 0,60 : 3 h 30 47,5 contre 45,4 ; 4 h 30 52,5 contre 49,6 ; 5 h 55 contre 51,0 ; 6 h **60 contre 53,9 (+6,1)** ;
  IF 0,61 : de 5 h à 6 h (jusqu'à 60 contre 55,9) ; IF 0,62 : 6 h (60 contre 57,9).
- **Déjà vrai avant le 098** (ligne « Très facile », inchangée) : IF 0,50 à 0,54 de 3 h 30 à 6 h, jusqu'à 45 contre
  35,9 g/h (IF 0,50, 6 h).
- Toutes ces cibles restent ≤ 60 g/h, sous le plafond selon la durée (90 g/h) : pas de risque digestif (R5).
- « reste ≤ 80 g/h » : vrai jusqu'à 3 h seulement ; la ligne Course atteint 85–90 g/h au-delà (déjà avant le 098).

## Proposition
Borner la phrase à 1–3 h (« De 1 h à 3 h, la cible sans FTP ne dépasse pas celle avec FTP de plus de 2 g/h … ») et
ajouter le cas des sorties longues très faciles (jusqu'à +6 g/h à IF 0,60, 6 h, toujours ≤ 60 g/h). Formulation à
valider par le PO ; aucun changement de seuil n'est demandé.
