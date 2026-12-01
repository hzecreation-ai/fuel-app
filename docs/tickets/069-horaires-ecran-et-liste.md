# Ticket 069 — Horaires des prises J (1/2) : écran, intervalle, liste, prise choisie

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.8 ; planche 2 écran 2 ; tickets 014, 028, 030 ; RAV-4
- **Parallélisme** : en même temps que 070 **à condition de respecter le partage des fichiers** : ce ticket possède `ScheduleScreens.kt` ; 070 possède `ScheduleTimelineView.kt` et `ScheduleTimeline.kt`. Les signatures entre les deux fichiers ne changent pas (sinon : se coordonner, le premier mergé gagne). Aussi en parallèle avec les autres écrans.

## Objectif
Habiller l'écran des horaires : titre « 6 prises sur 2 h 30 », intervalle réglé par un compteur, vue « Frise / Liste » en choix groupé, liste des prises, actions de la prise choisie et « Enregistrer les horaires » en bouton géant.

## Périmètre (`feature/fueling/ScheduleScreens.kt`)
- Titre en phrase (nombre de prises + durée) et sous-titre (départ, fin).
- Intervalle en `QuantityStepper` (pas de 5 min) avec « Recalculer les horaires » en pied du bloc ; réglage « Boire toutes les 10 / 15 / 20 min » en `ChoiceGroup`.
- Vue « Liste » : prises en `SegmentedGroup` (heure de course `figureSmall`, heure d'horloge, contenu), actions « Déplacer » + « Supprimer » (`Danger`, avec confirmation) ; « Ajouter » une prise.
- Dialogues (déplacer, ajouter, confirmation de recalcul) avec les composants du kit ; `InfoBlock` `Warning` « Horaires à recalculer » ; `EmptyState` sans prise.
- « Enregistrer les horaires » et « Démarrer la séance » en `FloatingBottomAction`.
- Écran en lecture seule ouvert depuis « Prises » pendant la séance (014) : même style, sans action de modification.

## Critères d'acceptation
- [ ] CA1 : le nombre de prises du titre égale celui de la liste, de la frise et de l'accueil (test Compose sur un même plan).
- [ ] CA2 : chaque prise est atteignable par une cible ≥ 48 dp ; la vue Liste donne toutes les actions sans geste fin.
- [ ] CA3 : heure de course et heure d'horloge affichées pour chaque prise.
- [ ] CA4 : « Supprimer » est en `Danger` et demande confirmation ; l'ambre n'est utilisé que pour les prises.
- [ ] CA5 : recalcul après modification manuelle : confirmation inchangée ; modifications non enregistrées protégées au retour.
- [ ] CA6 : à 200 %, aucune heure ni quantité tronquée.

## Tests existants impactés
`ScheduleScreenTest`, `ScheduleQaTest`, `ScheduleModelTest` (JVM, inchangé) : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : vue Liste, prise choisie, avertissement « à recalculer », lecture seule pendant la séance → `docs/captures/069-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
