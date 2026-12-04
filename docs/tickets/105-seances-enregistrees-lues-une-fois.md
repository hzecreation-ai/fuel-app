# Ticket 105 — Accueil : séances enregistrées lues une seule fois (partage du flux)

- **Statut** : à faire — avis de l'architecte attendu, suite de BUG-194 (04/12/2026)
- **Taille** : S
- **Dépendances** : BUG-194

## Contexte
Revue de BUG-194 : sur l'accueil, `savedByExternalId` est un `Flow` Room froid collecté deux fois (vignette, et entrée des passes de pré-calcul de `SessionPrecalculator`) : deux requêtes Room par écriture, et un décalage entre ce que montre la vignette et ce que voit le pré-calcul (cause de l'instabilité du test). Piste : partager le flux (`shareIn`/`stateIn` dans la bonne portée) ou faire dériver l'un de l'autre.

## À trancher par l'architecte
Portée du partage (ViewModel, repository, application), politique de démarrage/arrêt, effet sur la mort du processus et les tests existants, cohérence avec l'ADR 011 et l'horloge commune.

## Critères d'acceptation (à préciser après l'avis)
- [ ] Une seule collecte Room de `savedByExternalId` pour l'accueil ; vignette et pré-calcul voient la même émission.
- [ ] Aucun changement visible ; `PrecalculationAfterDeleteTest` et la suite complète verts.
