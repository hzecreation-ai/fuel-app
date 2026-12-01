# Ticket 071 — Historique J : liste et fiche d'une séance

- **Statut** : à faire
- **Taille** : M/L
- **Dépendances** : 058, 059, 060, 062 ; **réponse du PO à la question 5** des spécifications (tolérance « Comme prévu » et libellés « 50 g de moins ») avant de coder les phrases d'état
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

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : liste, liste vide, filtres sans résultat, fiche terminée, fiche « Pas démarrée », replanification → `docs/captures/071-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
