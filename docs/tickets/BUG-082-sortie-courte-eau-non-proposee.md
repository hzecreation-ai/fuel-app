# BUG-082 — Sortie courte : aucune boisson proposée, alors que la jauge Eau affiche une cible « Sous la cible »

- **Statut** : ouvert — signalé par le porteur sur le S25 (01/12/2026)
- **Gravité** : moyenne (incohérence visible, plan incomplet)
- **Lié à** : 028 (hydratation continue, règle « sortie courte »), BUG-042 et 050 (proposition), 016 et 015 (« À la soif »)

## Constat (porteur)
Sortie courte. Cibles : 19 g de glucides, 275 mL d'eau, 234 mg de sodium. Favoris : **EAU** (boisson, 0 g, 750 mL), ISO ta, ISO ta sodium, Gaume, Protein bar, Protein bar X.
- Plan proposé : **Protein bar X × 1**, soit 20 g, 0 mL, 200 mg.
- Jauge Eau : « 0 mL sur 275 mL — **Sous la cible** », alors que le texte affiche « Sortie courte : pas de plan de boisson imposé, bois selon la soif ».
- Attendu par le porteur : **ajouter la bouteille d'eau** (eau seule), puisque les glucides sont déjà couverts.

## Décision du porteur (01/12/2026)
**Proposer l'eau, même en sortie courte.** « Proposer un plan » ajoute une boisson pour approcher la cible d'eau. De préférence, ce sera l'**eau seule** (sans glucides) quand les glucides sont déjà couverts, pour ne pas les dépasser. Les boissons se comptent par 250 mL (028).

## Critères d'acceptation
- [ ] CA1 : reproduire le cas dans un test du moteur avec les valeurs exactes. Attendu : Protein bar X × 1 et EAU 250 mL, soit environ 20 g, 250 mL et 200 mg, dans la cible pour les trois jauges.
- [ ] CA2 : en sortie courte, l'étape eau est faite comme pour une sortie longue (pas de 250 mL, eau au plus près, plafonds et règles de BUG-042 et du 050). La règle « à la soif » du 028 ne s'applique plus à la proposition. Le texte « Sortie courte : pas de plan de boisson imposé… » est retiré ou remplacé, en cohérence avec la jauge.
- [ ] CA3 : la boisson choisie est la plus adaptée. Si les glucides sont déjà dans la cible, on prend une boisson qui ne les fait pas sortir de la zone, en général l'eau seule. Sinon, une boisson sucrée peut compléter.
- [ ] CA4 : les écrans « À la soif » des tickets 015 et 016 (séance en cours, historique) sont revus pour rester cohérents. Une séance courte avec une boisson au plan n'affiche plus « À la soif ».
- [ ] CA5 : non-régression (BUG-030, BUG-042, 050 et 052, propriétés) ; mise à jour de `ENGINE_VERSION` si l'ADR 006 l'impose. Validation métier par le PO : seuil, volume minimal, risque de boire trop (R5).
