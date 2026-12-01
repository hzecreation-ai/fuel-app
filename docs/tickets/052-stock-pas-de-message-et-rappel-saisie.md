# Ticket 052 — Stock : pas de message « Stock insuffisant », rappel de saisie du stock à la création d'un produit

- **Statut** : à faire — décisions du porteur (01/12/2026), après le 050
- **Taille** : S
- **Dépendances** : 049 (stock), 050 (proposition limitée au stock)

## Décisions du porteur (01/12/2026)
1. **Limite de la proposition** : un produit ne dépasse jamais son stock **quand celui-ci est renseigné**, quel que soit le produit, sauf les boissons, qui n'ont pas de stock. Un produit dont le stock **n'est pas renseigné** reste proposable **sans limite**, comme aujourd'hui.
2. **Pas de message « Stock insuffisant »** : quand la cible n'est pas atteignable à cause du stock, **aucun message** n'est affiché, les jauges suffisent. La raison habituelle du nutriment concerné, devenue fausse, reste masquée (règle du 050). Les autres raisons, qui n'ont rien à voir avec le stock, restent affichées.
3. **Rappel à la création d'un produit** : à l'enregistrement d'un **nouveau** produit personnel (hors boisson) dont le **stock est laissé vide**, un dialogue demande :
   « Stock non renseigné : le produit sera proposé sans limite. » — **Continuer** (enregistrer sans stock) / **Annuler** (revenir au champ Stock pour le saisir).

## Critères d'acceptation
- [ ] CA1 : le motif `STOCK_INSUFFICIENT`, ses textes et la liste des produits en cause sont retirés de l'écran. Le moteur peut garder le diagnostic s'il sert à masquer la raison devenue fausse, sans afficher de message. Aucun texte de stock dans la proposition.
- [ ] CA2 : non-régression du 050 : stock renseigné jamais dépassé, stock vide sans limite, boissons sans limite. Tests mis à jour.
- [ ] CA3 : dialogue de rappel à la création (pas à la modification) d'un produit non-boisson sans stock. « Annuler » met le focus sur le champ Stock ; « Continuer » enregistre. Une copie de générique ou de modèle est une création. Textes tutoyés, cibles ≥ 48 dp.
- [ ] CA4 : tests (aucun message stock, raisons hors stock conservées, dialogue Continuer et Annuler, pas de dialogue pour une boisson ni à la modification) ; captures `docs/captures/052-*.png` (dialogue).
