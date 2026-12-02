# Ticket 081 — Réglage : afficher les produits du ravito sur les séances planifiées

- **Statut** : à faire — demandé par le porteur (02/12/2026), pendant la recette du 064
- **Taille** : S
- **Dépendances** : 064 (lignes « Cette semaine » et « Tout voir » de l'accueil), 078 (écran Réglages), 031 (rangée de produits validée à l'époque)

## Contexte
Avant la refonte 024, la carte d'une séance prévue montrait les produits du plan en petites pastilles (ticket 031 : « gel ×4 »…). Le 064 les a remplacées par une pastille d'étape (« Ravito prêt », « À composer », « Horaires à caler »). Le porteur ne veut pas trancher pour tout le monde : il veut **un réglage**.

## Besoin (porteur, 02/12/2026)
« On va créer une option dans les réglages : afficher les produits du ravito dans les cartes des séances planifiées. Si activé, ils seront affichés. »

## Critères d'acceptation
- [ ] CA1 : dans Réglages, un interrupteur « Afficher les produits du ravito sur les séances planifiées » (tutoiement dans l'aide éventuelle), cible ≥ 48 dp, libellé lu.
- [ ] CA2 : **désactivé par défaut** (la liste reste épurée comme dans la direction J) ; le choix est mémorisé (DataStore du profil, comme `sipRemindersEnabled`), survit au redémarrage et à l'export / import des données (017) s'il couvre les préférences.
- [ ] CA3 : activé, chaque séance planifiée qui a un plan de ravito affiche, sous son nom et en plus de sa pastille d'étape, les pastilles des produits prévus (forme du nutriment principal, kit 059) avec leur quantité (« ×4 »), sur une ligne ; au-delà de la place, « +N ». Concerne les lignes « Cette semaine », « Tout voir » et le bloc héros de l'accueil.
- [ ] CA4 : désactivé, rien ne change par rapport au 064.
- [ ] CA5 : une séance sans plan n'affiche aucune pastille de produit, réglage activé ou non.
- [ ] CA6 : police 200 % sur 360 dp : rien de coupé, la rangée passe à la ligne ou se termine par « +N ».
- [ ] CA7 : le changement du réglage s'applique à l'accueil sans redémarrer l'appli.

## Notes
- La donnée existe déjà : `PlannedSession.plan` est toujours calculé par le ViewModel de l'accueil (noté par le 064).
- À faire après la fusion du 064, par le développeur du 078 (même écran Réglages) ou juste après lui, pour éviter un conflit sur `SettingsScreens.kt`.
- Décision du chef de projet : désactivé par défaut (le porteur a dit « si activé »). À confirmer par le porteur à la recette.
