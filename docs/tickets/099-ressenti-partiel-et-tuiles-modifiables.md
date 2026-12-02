# Ticket 099 — Ressenti : enregistrer une réponse partielle, « non renseigné » à l'affichage, tuiles modifiables

- **Statut** : à faire — demandé par le porteur (02/12/2026), essais sur le S25
- **Taille** : S
- **Dépendances** : 034 (échelles du ressenti), 072 (écran « Séance terminée » et fiche refaits), 016 (historique)

## Besoin (porteur, 02/12/2026)
« Je dois pouvoir enregistrer même si je ne remplis pas tout le formulaire. Et pour l'affichage après : si renseigné on l'affiche, sinon on affiche .. comme valeur pour dire que ce n'est pas renseigné. Il faut aussi que ces icônes soient cliquables et ça ramène à la page pour modifier. »

Aujourd'hui l'écran « Séance terminée » bloque l'enregistrement (« Réponds aux 3 questions pour enregistrer. »).

## Critères d'acceptation
- [ ] CA1 : « Enregistrer le ressenti » est actif dès qu'**au moins une** information est donnée (effort, forme, digestion, un symptôme ou une note). Sans rien, le bouton reste inactif (« Plus tard » existe) ; le message d'aide est mis à jour au tutoiement.
- [ ] CA2 : les questions non répondues sont enregistrées vides (`null`) ; aucune valeur inventée. Le modèle le permet déjà (`FeedbackEntity`, champs facultatifs) : pas de migration. Export / import (017) : un ressenti partiel s'exporte et se réimporte à l'identique.
- [ ] CA3 : sur la fiche de la séance, une tuile (Effort, Forme, Digestion) sans réponse affiche une icône neutre et la valeur « — » (« non renseigné » pour la lecture) au lieu d'une valeur. Le porteur a écrit « .. » : le signe exact se confirme à la recette.
- [ ] CA4 : chaque tuile (Effort, Forme, Digestion) et la carte des symptômes / note sont cliquables (cible ≥ 48 dp, libellé « Modifier … ») et ouvrent l'écran de modification du ressenti, comme « Modifier ».
- [ ] CA5 : les statistiques et comparaisons qui utilisent le ressenti (historique, comparaison au record, conseils) ignorent une réponse absente au lieu de la compter comme 0 ; tests.
- [ ] CA6 : police 200 % sur 360 dp : rien de coupé ; contrastes AA clair et sombre.

## Notes
- Décision du chef de projet : au moins une information pour enregistrer (le porteur a dit « même si je ne remplis pas tout »). À confirmer à la recette.
