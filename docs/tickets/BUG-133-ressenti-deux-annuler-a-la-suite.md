# BUG-133 — Ressenti ouvert depuis la fiche : deux « Annuler » à la suite, de sens opposés

- **Statut** : corrigé (02/12/2026, en revue avec le 072)
- **Gravité** : mineure (aucune perte de données : la boîte protège la saisie ; risque de confusion)
- **Trouvé par** : revue + QA du 072 (02/12/2026), hypothèse signalée par le développeur
- **Lié à** : 072, BUG-112 (textes de la boîte), HIS-2

## Étapes
1. Historique → fiche d'une séance → « Noter le ressenti » (ou « Modifier le ressenti »).
2. Choisir une réponse (ou cocher un symptôme).
3. Appuyer sur « Annuler » (bouton secondaire de la paire flottante).

## Attendu
Une boîte dont le choix « je ne veux pas jeter » ne porte pas le même mot que le bouton qui vient de demander de jeter.

## Obtenu
Boîte « Quitter sans enregistrer le ressenti ? » avec « Annuler » et « Quitter ». Le sportif qui vient d'appuyer sur « Annuler » (= jeter) se voit proposer un second « Annuler » qui veut dire l'inverse (= rester). Un double appui réflexe au même endroit ne fait pas ce qu'il croit (il reste sur l'écran). Pas de perte de saisie, mais un aller-retour déroutant.
Vérifié par `FeedbackJQaTest` « cancel from the record… » (comportement conforme à BUG-112, seul le libellé pose question). Rendu de la boîte : deux boutons texte de même poids (« Annuler » à gauche, « Quitter » à droite).

## Proposition (pour décision du PO)
Garder la boîte de BUG-112 telle quelle (mêmes textes sur les trois écrans : nouvelle séance, modification, ressenti) et renommer le bouton secondaire de l'écran ouvert **depuis la fiche** : « Annuler » → **« Quitter »** (`feedback_cancel`). Le geste devient « Quitter » puis, dans la boîte, « Quitter » pour confirmer ou « Annuler » pour revenir : le mot répété confirme, comme dans les boîtes de suppression de l'appli. « Plus tard » (fin de séance) ne change pas.
Coût : une chaîne, les tests qui cherchent `feedback_cancel` (`FeedbackJQaTest`, `HistoryScreensTest`, `HistoryQaScreensTest`) suivent la ressource ; `docs/tests.md` §65.
Autre option : laisser tel quel (la boîte nomme clairement l'action « Quitter sans enregistrer ») si le PO juge le doublon acceptable.

## Décision (chef de projet, par délégation du porteur, 02/12/2026)
Proposition de la QA retenue : la boîte de BUG-112 reste identique sur les trois écrans ; seul le bouton secondaire de l'écran ressenti ouvert depuis la fiche (`feedback_cancel`) devient « Quitter ». « Plus tard » (fin de séance) ne change pas.

## Correction (développeur, 02/12/2026)
- `res/values/strings_history.xml` : `feedback_cancel` = « Quitter ».
- `FeedbackJQaTest` « cancel from the record… » : commentaires mis à jour, vérifie que le bouton de l'écran dit « Quitter » et diffère du « Annuler » (rester) de la boîte. Les autres tests cherchent la ressource ou passent par « Plus tard » : inchangés.
- À vérifier : `docs/tests.md` §65 cite encore « Annuler » (section de la QA, non modifiée par le développeur).
