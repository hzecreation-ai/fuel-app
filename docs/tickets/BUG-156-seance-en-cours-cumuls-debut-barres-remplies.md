# BUG-156 — Séance en cours : au démarrage, cumuls « 0 / 0 g OK » avec des barres déjà remplies

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — vu par le porteur sur le S25 (02/12/2026, capture à 0:00:09)
- **Gravité** : moyenne (information fausse à l'écran pendant l'effort)
- **Lié à** : 068 (cumuls J), 015/037 (réalisé sur cible)

## Constat
À 0:00:09, la section « Réalisé / cible à 0:00 » affiche « Glucides 0 / 0 g OK », « Eau 1 / 1 mL OK », « Sodium 0 / 1 mg OK », avec des **barres vertes partiellement remplies** (≈ 30 %, 85 %, 25 %) alors que rien n'a été pris. Le « 1 mL » et le « 1 mg » viennent de la boisson en continu comptée sur 9 s.

## Attendu
- Au tout début (cible encore nulle ou quasi nulle), pas de faux « OK » ni de barre remplie : la barre est vide tant que le réalisé est nul, et son remplissage correspond au rapport réalisé / cible (borné), jamais à une valeur arbitraire.
- Tant que la cible cumulée est inférieure au plus petit pas affichable (ex. < 1 g, < 10 mL, < 10 mg), afficher un état neutre (« À venir » ou la cible de la séance), pas « OK ».
- Vérifier le calcul de la largeur de barre (mise à l'échelle, unités, bornes) et la boisson en continu (ne pas afficher « 1 / 1 mL » au bout de quelques secondes).

## Critères d'acceptation
- [ ] CA1 : à 0:00 et pendant les premières minutes, aucune barre n'est remplie sans prise réelle.
- [ ] CA2 : pas de « OK » tant que la cible cumulée est sous le pas d'affichage ; état neutre à la place.
- [ ] CA3 : la largeur de la barre = réalisé / cible, bornée à [0, 1] (test JVM avec plusieurs valeurs).
- [ ] CA4 : principe « prescrire, pas contrôler » respecté (aucun jugement).

## Réalisation (développeur, 02/12/2026)

### Cause
- À 0:00 la cible cumulée est nulle : l'écran forçait la barre **pleine** (`fillMaxWidth(if (target > 0) fraction else 1f)`) avec l'état « OK ».
- À 0:09, la boisson en continu (ticket 028) donne des fractions (0,4 g, 1,1 mL…) : la barre utilisait ces valeurs brutes alors que le texte les arrondit (« 0 / 0 g » avec une barre à 30 %).

### Fait
- `LiveSessionModel` : nouvel état `ProgressState.NOT_YET` (« À venir », neutre) tant que la cible cumulée est sous le pas d'affichage — 1 g, 10 mL, 10 mg (`CARBS_STEP_G`, `WATER_STEP_ML`, `SODIUM_STEP_MG`) — **et** qu'aucune prise réelle `TAKEN` n'apporte ce nutriment (une prise faite dans les premières secondes reste affichée). Un nutriment sans débit garde son comportement (« OK »).
- `LiveSessionModel.barLevel(realized, target)` et `NutrientProgress.barLevel` : réalisé ÷ cible **sur les valeurs affichées** (arrondies), borné à [0, 1] ; vide si rien n'est réalisé ; vide en « À venir » / « À la soif ». L'écran n'utilise plus `NutrientKit.level` pour cette barre et ne dessine rien à 0.
- Écran : en « À venir », la ligne montre le débit de la séance (« 80 g/h », libellés `live_rate_*` existants), le mot « À venir », badge neutre et barre vide ; aucun jugement (CA4).
- Libellé ajouté : `live_state_not_yet` (« À venir ») dans `strings_live_cancel.xml`. Libellés renommés : aucun.

### Comment tester
- Auto : `LiveSessionModelTest` (4 tests BUG-156, dont CA3 avec plusieurs valeurs), `LiveSessionCancelScreenTest` (`BUG-156 - at 0 09…`).
- Sur téléphone : démarrer une séance avec boisson au plan : à 0:09, trois lignes « À venir » avec barres vides ; vers 1 min les glucides, vers 1 min 15 – 1 min 30 l'eau et le sodium passent à « réalisé / cible ».
- Captures : `docs/captures/BUG-155-156-avant-debut-*.png` (reproduit le constat : « 0 / 0 g OK », barres remplies) et `…-apres-debut-*.png`.

### Hypothèse (à confirmer par le PO)
- La boisson en continu reste comptée au prorata dans le réalisé (modèle du ticket 028, « prescrire, pas contrôler ») : passé le pas d'affichage (environ 1 à 2 min), la barre d'eau se remplit avec la boisson prescrite, sans prise notée. CA1 est donc lu comme « aucune barre remplie tant que la cible ne se lit pas », pas « jamais de barre sans prise notée ». Si le PO veut exclure la boisson du réalisé, c'est un changement de modèle à part.

## Revue + QA (02/12/2026)

**Verdict : vert, prêt à fusionner**, avec un défaut voisin fiché pour décision. Détail : `docs/tests.md` §74.

- Revue : cause bien identifiée (barre forcée pleine à cible nulle, valeurs brutes vs texte arrondi). `NOT_YET` neutre tant que la cible est sous le pas et sans prise réelle ; `barLevel` sur les valeurs affichées, borné. Pas de jugement en « À venir » (CA4).
- CA1 à CA4 : OK au sens de l'hypothèse du développeur. 200 % sur 360 dp : lignes « À venir » entières (`LiveSessionCancelQaTest`).
- **Avis QA sur l'hypothèse 1 (pour le PO)** : garder la boisson au prorata (modèle 028, « prescrire, pas contrôler ») ; mais l'eau et le sodium montrent « OK » et une barre pleine dès ≈ 1 min 30 sans prise notée : le CA1 n'est tenu qu'au sens « pas de barre tant que la cible ne se lit pas ». Le PO doit valider cette lecture.
- **BUG-157** (mineur) : un nutriment sans débit (glucides 0 g/h, séance ≤ 30 min ou facile) affiche « 0 / 0 g OK » toute la séance, et « 25 / 0 g OK » barre pleine après une prise ; contraire à la lettre du CA2. Décision PO (libellé de l'état neutre).
