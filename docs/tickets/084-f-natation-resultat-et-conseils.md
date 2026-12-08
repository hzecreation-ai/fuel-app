# Ticket 084-f — Natation : résultat, détail du calcul, conseils avant / après

- **Statut** : à faire
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-e ; maquettes 084-a (« résultat ») validées
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — note technique (b), décision D4

## Objectif
Afficher le résultat d'une séance de natation à partir du seul résultat du moteur (`intakesDuring`, conseils, avertissements, étapes), sans aucune règle de sport dans l'écran.

## Critères d'acceptation
- [ ] CA1 — **Rien pendant** : quand `intakesDuring` est `None`, l'écran de résultat montre « Pendant : rien à prendre » et la raison (piscine, durée, pas de ravitaillement), **sans** jauges de glucides / eau / sodium ni bouton « Ravito » ; CA3, CA5 et CA6 du 084 (piscine 60 min, toute durée en piscine, eau libre sans ravitaillement).
- [ ] CA2 — **Conseils avant / après** rendus depuis les codes du moteur, textes tutoyés : avant (repas ou collation riche en glucides 2–3 h avant ; grand verre d'eau au moins 2 h avant ; collation 30–60 g dans l'heure avant quand le moteur la prescrit, CA4 et CA7 du 084) ; après (bois selon ta soif ; repas habituel ; récupération selon Q9). **Jamais** « bois beaucoup » ni volume au-delà (CA14 du 084).
- [ ] CA3 — Message « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur » quand le moteur l'émet (eau libre sans ravitaillement, CA6 du 084).
- [ ] CA4 — **Eau libre avec ravitaillement** : cibles par heure (CA8, CA9 du 084) ; l'étape « Plafond » du détail affiche le plafond retenu **et son origine** (plafond de la natation, « intestin entraîné », ou plafond de la méthode — risque « double plafond » de l'ADR 013) ; plafond d'eau de 400 mL/h nommé quand il s'applique.
- [ ] CA5 — **Détail du calcul** d'une séance de natation : sudation estimée d'après l'eau (température retenue ou « valeur par défaut », combinaison), jamais l'air ; pour une séance sans prise, seulement la durée, l'estimation de la perte et la perte de poids attendue (aucune étape de cible, voir note technique (b)).
- [ ] CA6 — **Séance enregistrée** (historique, carte de l'accueil) : même affichage à partir du recalcul (`SessionTargets`) ; si seules les cibles enregistrées sont lisibles, des cibles toutes nulles valent « rien pendant ».
- [ ] CA7 — Aucun texte ne parle de froid, d'hypothermie ni de désorientation comme d'un effet de la nutrition (CA10 du 084) : test sur les chaînes de la natation.
- [ ] CA8 — Tests : modèle d'écran du résultat (`ResultScreenModel`) pour piscine 60 min / 2 h, eau libre sans ravitaillement 3 h, avec ravitaillement 1 h 15 et 3 h (avec et sans intestin entraîné) ; captures de contrôle ; vélo, course et trail inchangés (tests existants verts sans changement de valeur attendue).
- [ ] CA9 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
`app/.../feature/session/ResultScreens.kt`, `feature/session/EngineTexts.kt`, modèle d'écran du résultat, `feature/history/` (fiche d'une séance), carte de séance de l'accueil si elle affiche les cibles, ressources de chaînes ; tests `feature/session/`.

## Hors périmètre
Plan de ravito, horaires, séance en cours, carte accompagnateur (084-g). Pesée avant / après (Q7 du PO).
