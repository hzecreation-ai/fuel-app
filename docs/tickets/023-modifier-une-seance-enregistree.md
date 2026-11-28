# Ticket 023 — Modifier une séance enregistrée

- **Statut** : à faire — **prioritaire** (remarque du porteur en test sur son S25, 28/11/2026), à traiter avec / juste après le 022, avant le 015
- **Taille** : M
- **Dépendances** : 010 (saisie/résultat, instantané), 013 (ravito), 014 (horaires), 008 (`SessionRepository`)
- **Réf.** : CAL-1/2, HYD-1, RAV-2/4

## Constat
Une fois une séance enregistrée, on ne peut plus changer ses paramètres (durée, heure/jour de départ, sport, intensité, météo…). Il faut pouvoir la corriger.

## User story
En tant que sportif, je veux modifier une séance prévue (durée, départ, intensité, météo…), afin de garder mes besoins, mon ravito et mes horaires à jour sans recréer la séance.

## Critères d'acceptation
- [ ] CA1 : depuis l'accueil (séance prévue) et depuis le résultat d'une séance enregistrée, une action « Modifier la séance » ouvre le formulaire pré-rempli avec **toutes** les valeurs de la séance (sport, jour et heure de départ, durée, mode et intensité, parcours trail, température/humidité, origine Intervals conservée).
- [ ] CA2 : « Calculer » recalcule ; « Mettre à jour la séance » remplace l'instantané (entrées, paramètres moteur, détail, cibles, version moteur) **sur la même séance** (pas de doublon, même id).
- [ ] CA3 : impact sur le ravito et les horaires :
  - changement de l'heure/du jour de départ seulement : plan et horaires conservés (heures relatives inchangées, heures réelles recalculées) ;
  - changement de durée/intensité/sport/météo : les cibles changent → le plan est conservé mais réévalué (jauges/avertissements à jour) et l'utilisateur est prévenu que **les horaires doivent être recalculés** (prises PENDING régénérées à la demande ; message clair avant d'écraser des ajustements manuels).
- [ ] CA4 : seules les séances `DRAFT`/`PLANNED` sont modifiables ; une séance en cours ou terminée reste en lecture seule (le ressenti/historique relève du 016).
- [ ] CA5 : une séance venant d'Intervals.icu garde son origine et son id externe ; le travail prévu est effacé si durée/IF changent (règle BUG-024).
- [ ] CA6 : supprimer une séance prévue (avec confirmation) — utile si l'entraînement est annulé.
- [ ] Survie à la rotation / mort du processus, accessibilité, textes FR ; tests ViewModel/dépôt (mise à jour sans doublon, conservation du plan, régénération des horaires) et Compose.

## Hors périmètre
Modifier une séance terminée (016), historique des versions d'une séance.
