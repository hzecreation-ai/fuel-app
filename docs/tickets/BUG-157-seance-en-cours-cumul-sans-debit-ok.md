# BUG-157 — Séance en cours : un nutriment sans débit affiche « 0 / 0 g OK » toute la séance

- **Statut** : corrigé au ticket 080 (02/12/2026), en revue — « Pas prévu » sans barre (décision du chef de projet, délégation du porteur ; « prescrire, pas contrôler ») — trouvé à la QA de BUG-156 (02/12/2026), décision PO attendue
- **Gravité** : mineure (pas de faux jugement « En retard », mais un « OK » sans objet pendant l'effort)
- **Lié à** : BUG-156 (CA2), 068 (cumuls J), 015/037 (réalisé sur cible)

## Constat
`LiveSessionModel.progress` garde l'état `OK` pour un nutriment dont le débit de la séance est nul (`!(ratePerHour > 0.0) -> OK`), choix explicite du développeur de BUG-156 (« un nutriment sans débit garde son comportement »). Or un débit nul arrive en vrai : la matrice glucides du moteur donne **0 g/h** pour les séances de 30 min ou moins et pour les séances faciles (`PerceivedEffortParameters.DEFAULT_MATRIX`, avertissement `SHORT_SESSION_NO_INTAKE`). La cible cumulée reste alors à 0, sous le pas d'affichage, pendant **toute** la séance.

## Étapes
1. Créer une séance courte (≤ 30 min) ou très facile dont la cible glucides est 0 g/h, avec de l'eau au plan.
2. La démarrer et regarder « Réalisé / cible ».
3. Variante : noter « Pris » une prise contenant des glucides (gel pris quand même).

## Attendu (CA2 de BUG-156)
« Pas de « OK » tant que la cible cumulée est sous le pas d'affichage ; état neutre à la place. » Pour un nutriment sans cible : état neutre (par exemple « Pas de cible » ou la ligne masquée, à trancher par le PO), barre vide, aucun jugement.

## Obtenu
- Toute la séance : « Glucides 0 / 0 g OK », badge d'état vert (la barre est désormais vide, elle était pleine avant BUG-156).
- Variante : « Glucides 25 / 0 g OK » et **barre pleine** (`LiveSessionModel.barLevel` renvoie 1 quand la cible affichée est 0 et le réalisé positif).

## Piste
Dans `progress.of`, traiter `ratePerHour <= 0` comme un état neutre (le `NOT_YET` actuel ou un état dédié) et ne pas remplir la barre ; libellé à choisir par le PO. Ajouter un test JVM (débit 0, avec et sans prise « Pris »).

## Décision et correction (ticket 080, 02/12/2026)
- Décision du chef de projet (délégation du porteur ; « prescrire, pas contrôler ») : un nutriment sans débit dans la séance affiche **« Pas prévu »**, sans « réalisé / cible », sans barre, sans état, toute la séance, même si une prise réelle en apporte. Avant le départ (cible de la séance), même ligne au lieu de « 0 g/h ».
- `LiveSessionModel` : nouvel état `ProgressState.NOT_PLANNED` pour un débit nul, négatif ou invalide (avant : `OK`) ; barre à 0. `LiveSessionScreen` : ligne à mot seul (comme « À la soif »), badge neutre. Texte `live_not_planned` (`strings_closure.xml`).
- Tests : `LiveSessionModelTest` (débit 0 sur toute la séance, avec et sans gel pris ; débit négatif ou NaN ; ancien test « a zero rate is always OK » adapté au nouvel attendu) ; `LiveSessionNotPlannedTest` (écran en cours, gel pris, avant le départ).
