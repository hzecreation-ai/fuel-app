# Ticket 050 — « Proposer un plan » tient compte du stock disponible

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : M
- **Dépendances** : 049 (stock des produits), BUG-042 (proposition de plan), 006 (moteur de composition)

## Besoin (porteur)
Aujourd'hui, « Proposer un plan » ignore le stock : le moteur ne le connaît pas. Le porteur veut que la proposition **n'utilise pas plus d'unités qu'il n'y en a en stock**, et donc qu'elle **tienne compte de la quantité disponible** de chaque produit.

## Décision du porteur (30/11/2026)
- La proposition est **limitée au stock** : un produit épuisé (stock 0) est écarté, et un produit en stock limité n'est pas proposé au-delà de son stock.
- Un produit dont le stock n'est **pas suivi** (stock vide) et les **boissons** (pas de stock, ticket 049) sont **sans limite**.

## Critères d'acceptation
- [ ] CA1 : le moteur reçoit, pour chaque favori, un nombre maximal d'unités (null = sans limite) et ne le dépasse jamais. Un produit à 0 n'est jamais proposé.
- [ ] CA2 : quand le stock d'un produit est atteint, le moteur complète avec les autres favoris, selon les mêmes règles que BUG-042 : préférence sodium, plafonds, au plus 2 solides par heure.
- [ ] CA3 : si la cible ne peut pas être atteinte à cause du stock, un motif dédié et tutoyé est affiché, par exemple « Stock insuffisant : il te manque des gels pour atteindre ta cible ». Il ne doit pas être confondu avec les autres raisons.
- [ ] CA4 : le stock pris en compte est celui au moment de la proposition. Aucune réservation : le stock ne baisse qu'avec les prises « Pris » (049).
- [ ] CA5 : sans aucun stock suivi, le plan est identique à celui d'aujourd'hui (non-régression BUG-042 et BUG-030, tests de propriétés). `ENGINE_VERSION` est incrémentée si l'ADR 006 l'exige.
- [ ] CA6 : tests (épuisé écarté, limite atteinte puis complément, cible inatteignable avec motif, non suivi sans limite, boisson sans limite) ; couverture du moteur ≥ 90 %.
