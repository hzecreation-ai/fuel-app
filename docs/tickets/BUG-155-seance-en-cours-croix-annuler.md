# BUG-155 — Séance en cours : croix pour annuler une séance démarrée

- **Statut** : à corriger — demandé par le porteur sur le S25 (02/12/2026)
- **Gravité** : moyenne (une séance démarrée par erreur ne peut pas être annulée)
- **Lié à** : 015 (séance en cours), 067/068 (écran J), BUG-138 (croix « Fermer » du parcours)

## Constat
Sur l'écran de la séance en cours, on ne peut que mettre en pause ou terminer (appui long). Une séance démarrée par erreur finit forcément dans l'historique.

## Décision du porteur (02/12/2026)
Une petite croix en haut à droite **annule la séance** : après confirmation, la séance redevient « prévue » comme avant le démarrage, rien n'est enregistré dans l'historique.

## Comportement attendu
- Croix (≥ 48 dp, description « Annuler la séance »), en haut à droite, sur fond noir, contraste ≥ 3:1, discrète pour ne pas être touchée par erreur en course (elle n'agit qu'après confirmation).
- Boîte : « Annuler la séance ? — Le chrono et les prises notées seront effacés ; la séance redevient prévue. » Boutons texte « Annuler la séance » / « Continuer », sans mise en avant de l'action destructrice (comme BUG-112).
- Confirmé : chrono arrêté, rappels et notifications de la séance annulés (service de premier plan arrêté), prises marquées « Pris » / « Sauté » remises en attente, statut remis à `PLANNED`, dates de démarrage et pauses effacées ; retour à l'accueil où la séance réapparaît prête à démarrer.
- Le plan de ravito et les horaires enregistrés sont **conservés**.

## Critères d'acceptation
- [ ] CA1 : croix présente pendant la séance (en cours et en pause), ≥ 48 dp.
- [ ] CA2 : « Continuer » ne change rien ; la séance continue.
- [ ] CA3 : « Annuler la séance » remet la séance « prévue » (même id), sans entrée dans l'historique, rappels et notification arrêtés.
- [ ] CA4 : plan et horaires conservés ; les prises reviennent « en attente ».
- [ ] CA5 : survit à la rotation et à la mort du processus (la boîte reste ouverte ou se referme proprement, jamais d'annulation sans confirmation).
- [ ] CA6 : tests dépôt (remise à `PLANNED` en une transaction), ViewModel et Compose.

## Note
Touche les données (transition `RUNNING`/`PAUSED` → `PLANNED`) : vérifier qu'aucune règle du dépôt (`updateCalculation`, BUG-…) ne l'interdit ; si une méthode de dépôt est ajoutée, elle est atomique et testée.
