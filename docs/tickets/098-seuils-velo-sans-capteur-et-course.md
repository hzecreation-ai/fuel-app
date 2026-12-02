# Ticket 098 — Vélo sans capteur : seuils IF → niveau ressenti, cohérence avec la course

- **Statut** : à faire plus tard — décision du porteur (02/12/2026), à traiter avec la décision D1 course
- **Taille** : S (code) + étude PO

## Contexte
Source : étude métier du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md`, §4.
Une séance vélo d'Intervals.icu sans FTP au profil est convertie en niveau ressenti : `PlannedWorkoutMapper.levelOf` classe IF 0,76 en « Facile » (seuil < 0,80). La même séance donne alors 15 g/h au lieu de 28 g/h avec FTP (facteur 2 à 1 h). CAL-2 CA4 demande que cet écart soit documenté ; il ne l'est pas.

## Piste du PO
Seuils proposés : < 0,65 très facile, < 0,75 facile, < 0,85 tempo, < 0,95 seuil (choix du projet, à valider avec D1 course, encore en attente, y compris son point ouvert 1 h 30–2 h).

## Critères d'acceptation (à préciser)
- [ ] Seuils validés par le porteur et documentés (CAL-2 CA4).
- [ ] Écart vélo avec / sans capteur réduit pour une même séance, testé.
