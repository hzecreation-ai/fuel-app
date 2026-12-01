# Ticket 072 — Séance terminée et ressenti (J)

- **Statut** : à faire
- **Taille** : S/M
- **Dépendances** : 058, 059
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`FeelingScale`), §3.10 ; tickets 016, 034, 042 ; HIS-2
- **Parallélisme** : en même temps que 071 (ce ticket possède `FeedbackScreen.kt` et `FeedbackScales.kt` ; `FeelingViews.kt` appartient à 071) et que les autres écrans.

## Objectif
Après la séance, retour au thème de l'appli : résumé en trois jauges « réalisé sur prévu », une question par bloc, et la paire « Plus tard » + « Enregistrer le ressenti ».

## Périmètre
- `FeedbackScreen.kt` : résumé en trois `ShapeGauge` (fin de séance seulement) ; une question par bloc ; symptômes et commentaire en composants du kit ; paire « Plus tard » + « Enregistrer le ressenti » en `FloatingBottomAction`.
- `FeedbackScales.kt` : `FeelingScale` (dans `feature/history/`) : 3 à 5 choix, pictogramme + mot, choisi = tonal + contour citron ; pictogrammes du 034 / 042 redessinés au trait de 2 dp (dessins originaux).

## Critères d'acceptation
- [ ] CA1 : faisable en moins de 30 s : 3 appuis + « Enregistrer » (test Compose qui compte les actions).
- [ ] CA2 : chaque choix = pictogramme + mot, cible ≥ 56 dp ; choix sélectionné repérable sans la couleur (contour).
- [ ] CA3 : « Plus tard » ne perd rien (séance déjà terminée, ressenti à noter depuis l'historique) ; modifications non enregistrées protégées au retour.
- [ ] CA4 : à 200 %, les choix s'empilent en colonne, aucun mot coupé.

## Tests existants impactés
`FeedbackScalesTest`, `FeedbackScalesQaTest`, `FeedbackLabelsWrapQaTest`, tests du ressenti dans `HistoryScreensTest` : textes et descriptions conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : fin de séance, ressenti depuis l'historique → `docs/captures/072-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
