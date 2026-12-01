# Ticket 071 — Historique J : liste et fiche d'une séance

- **Statut** : à faire
- **Taille** : M/L
- **Dépendances** : 058, 059, 060, 062 ; **réponse du PO à la question 5** des spécifications (tolérance « Comme prévu » et libellés « 50 g de moins ») : donnée le 01/12/2026, voir « Décisions du PO »
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.11, §3.12 ; planche 2 écrans 3 et 4 ; tickets 016, 034, 042, 045, 053 ; HIS-1, HIS-3
- **Parallélisme** : en même temps que 072 **à condition de respecter le partage** : ce ticket possède `HistoryScreens.kt`, `HistoryRoutes.kt`, `ReplanPanel.kt` et `FeelingViews.kt` ; 072 possède `FeedbackScreen.kt` et `FeedbackScales.kt`. Aussi en parallèle avec les autres écrans.

## Objectif
L'historique devient un onglet de J : titre et compteur, filtres en choix groupés défilants, une séance = une ligne haute avec mini-jauge et ressenti en mots ; la fiche montre « réalisé sur prévu » en trois jauges.

## Périmètre
- **Liste** : titre d'onglet + compteur (« 3 séances sur 30 jours ») ; filtres sport et période en deux `ChoiceGroup` défilants (coche sur le filtre actif) ; ligne segmentée : jour, nom, sport et durée, mini-jauge fleur « 140 / 190 g », ressenti en trois mots, `StatusPill` (« Pas démarrée » ambre à sablier, « Terminée ») ; états vide (« Pas encore de séance. Ta première sortie arrivera ici. ») et filtres sans résultat (« Rien sur cette période » + « Tout afficher »).
- **Fiche** : trois `ShapeGauge` « réalisé sur prévu » et phrase de bilan ; ressenti en trois tuiles connectées + symptômes + note, lien « Modifier » dans l'en-tête de section (description « Modifier le ressenti ») ; prises en liste segmentée avec pastille-bascule « Pris » / « Marquer pris » (cible 48) ; mention « dont ≈ 50 g estimés » ; « Supprimer la séance » en bouton `Danger` texte, avec confirmation.
- **Séance « Pas démarrée »** (053) : pas de jauges ; bloc d'explication + paire « Replanifier » + « Enregistrer comme faite » (≥ 56 dp) ; panneau de replanification (`ReplanPanel.kt`) avec `ChoiceGroup` (Aujourd'hui, Demain, Autre date) et `FuelTextField` pour l'heure.
- **Phrases d'état** (« Comme prévu », « 50 g de moins ») : fonction pure testée en JVM, tolérance donnée par le PO (réponse notée ici).
- Textes nouveaux dans `res/values/strings_history_j.xml`.

## Critères d'acceptation
- [ ] CA1 : une ligne entière est cliquable (≥ 56 dp) et ouvre la fiche ; le ressenti est lisible en mots.
- [ ] CA2 : le filtre actif est marqué par une coche en plus de la couleur ; filtres conservés à la mort du processus (inchangé).
- [ ] CA3 : la dernière ligne n'est pas cachée par la barre flottante.
- [ ] CA4 : fiche : prévu et réalisé lisibles pour les trois nutriments sans défiler (360 × 780, 100 %) ; l'estimé est distingué du confirmé par un texte.
- [ ] CA5 : « Supprimer » demande confirmation ; « Replanifier » et « Enregistrer comme faite » au pouce, ≥ 56 dp ; parcours du 053 inchangé (tests verts).
- [ ] CA6 : phrases d'état conformes à la réponse du PO (tests JVM aux bornes).
- [ ] CA7 : à 200 %, jauges en lignes, aucune valeur tronquée.

## Tests existants impactés
`HistoryScreensTest`, `HistoryQaScreensTest`, `HistoryQaTest`, `HistoryViewModelTest` (inchangé), `HistoryCaptureTest`, tests du 053 (`ReplanScreenTest`) : textes conservés. Les puces de filtre deviennent des options de `ChoiceGroup` : `assertIsSelected` reste valable (060, CA1).

## Décisions du PO (01/12/2026)
Réponse à la question 5 des spécifications J (déléguée par le porteur). Principe : l'historique **compare au plan**, il ne juge pas la consommation (prescrire, pas contrôler). On dit donc « Comme prévu » et « de moins / de plus », jamais « Dans la cible », « trop », « pas assez », « bien » ou « attention ». Le réalisé est déclaratif et la boisson estimée : les mots restent factuels.

**D1 — Référence et tolérance**
- Référence = le **prévu** de la séance (`NutrientRecord.planned`), pas la cible du moteur.
- Tolérance **identique aux jauges du ravito** (une seule notion de « proche » dans l'appli), lue dans les mêmes paramètres (`inRangeTolerance`, `sodiumLowerTolerance`), jamais recopiée en dur :
  - glucides et eau : ± 10 % du prévu ;
  - sodium : − 20 % / + 10 % du prévu (BUG-042, décision du porteur du 30/11).
- Bornes **incluses** : « Comme prévu » si `prévu × (1 − basse) ≤ réalisé ≤ prévu × (1 + haute)`.
- Comparaison faite sur les **valeurs affichées** (arrondies) pour que le chiffre et le mot ne se contredisent jamais (même esprit que `gaugeDecimals`) : glucides au gramme, eau à 10 mL près, sodium à 10 mg près. L'écart affiché = réalisé arrondi − prévu arrondi.
- Choix du projet [INCERTAIN] pour le pas d'arrondi (10 mL, 10 mg) ; la tolérance elle-même est déjà validée côté ravito.

**D2 — Libellés exacts** (sous la jauge, 2 lignes max à 100 dp ; la description d'accessibilité dit la phrase longue)
| Situation | État de la jauge | Texte affiché | Description |
|---|---|---|---|
| Dans la tolérance | `InTarget` (vert, coche) | « Comme prévu » | « Comme prévu » |
| En dessous | `Below` (jaune, flèche bas) | « 50 g de moins » · « 400 mL de moins » · « 150 mg de moins » | « 50 g de moins que prévu » |
| Au-dessus | `Above` (corail, flèche haut) | « 50 g de plus » · « 400 mL de plus » · « 150 mg de plus » | « 50 g de plus que prévu » |
| Prévu nul, réalisé > 0 | `Above` | « 20 g hors plan » | « 20 g pris hors plan » |
| Prévu nul, réalisé nul | `Empty` | « Non prévu » | « Non prévu » |
| Eau ou sodium « à la soif » (`byThirst`) | `Empty`, sans chiffre de prévu | « À la soif » | « Bu à la soif, sans plan » |

Nombres : espace insécable avant l'unité, espace fine insécable pour les milliers (« 1 200 mL de moins »). Valeur estimée : « dont ≈ 400 mL estimés » sous la jauge (§3.12), arrondi identique.

**D3 — Phrase de bilan** (sous les trois jauges, `bodyMedium`, nutriments « à la soif » ou « Non prévu » ignorés)
- Tous « Comme prévu » : « Ravito pris comme prévu. »
- Sinon : « Écart au plan : glucides. » / « Écart au plan : glucides et eau. » / « Écart au plan : glucides, eau et sodium. » (ordre fixe glucides, eau, sodium).
- Séance terminée plus courte que prévu (durée réelle < 90 % de la durée prévue, `kind == DONE`) : phrase ajoutée « Séance plus courte que prévu (2 h 05 au lieu de 2 h 30). » — elle explique un « de moins » sans le juger. Séance interrompue (`ABANDONED`) : « Fin de séance inconnue : le réalisé est une estimation. »
- Aucun plan (`hasPlan == false`) : pas de jauges ni de bilan, phrase « Pas de plan de ravito pour cette séance. »

**D4 — Liste** : la mini-jauge fleur « 140 / 190 g » prend l'état glucides de D1 (couleur + icône) ; pas de phrase sur la ligne (place), la description dit « Glucides : 140 g sur 190 g prévus, 50 g de moins ». Séance « Pas démarrée » : pas de mini-jauge.

**Cohérence vérifiée** : ravito = plan comparé à la **cible** (± 10 %, sodium − 20 / + 10 %, libellés « Dans la cible ») ; historique = réalisé comparé au **plan**, mêmes bornes, mots différents (« Comme prévu ») parce que la référence n'est pas la même. La séance en cours garde sa propre règle (écart d'une prise, `LiveSessionModel`), adaptée au suivi en direct : non modifiée.

**Critères de recette ajoutés** (complètent CA6, tests JVM aux bornes) :
- [ ] R1 : glucides prévus 190 g : 171 g → « Comme prévu » ; 170 g → « 20 g de moins » ; 209 g → « Comme prévu » ; 210 g → « 20 g de plus ».
- [ ] R2 : sodium prévu 1 000 mg : 800 mg → « Comme prévu » ; 790 mg → « 210 mg de moins » ; 1 100 mg → « Comme prévu » ; 1 110 mg → « 110 mg de plus ».
- [ ] R3 : eau prévue 1 500 mL, réalisé 1 348 mL (affiché 1 350) → « Comme prévu » ; 1 344 mL (affiché 1 340) → « 160 mL de moins ».
- [ ] R4 : `byThirst` → « À la soif », aucune flèche ; prévu 0 et réalisé 0 → « Non prévu ».
- [ ] R5 : aucun libellé de l'historique ne contient « cible », « trop », « pas assez » ni « bien » (test sur les ressources `strings_history_j.xml`).
- [ ] R6 : bilan « Séance plus courte que prévu » présent à 89 % de la durée prévue, absent à 90 %.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : liste, liste vide, filtres sans résultat, fiche terminée, fiche « Pas démarrée », replanification → `docs/captures/071-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
