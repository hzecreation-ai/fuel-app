# Ticket 084 — Règles métier propres à un sport (natation, ski de fond) — étude PO

- **Statut** : à faire plus tard — à instruire par le PO, le porteur décide d'ajouter un sport ou non
- **Taille** : M (métier) + S (code une fois 083 fait)
- **Dépendances** : 083 (catalogue des sports)

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 « Estimation de l'effort » et recommandation 2.
Le moteur calcule la même chose pour vélo, course et trail : il n'a aucun moyen d'exprimer une règle propre à un sport. Or en natation on ne mange ni ne boit dans l'eau, la sudation en eau froide diffère, le contenant n'est ni un bidon ni une flasque.

## À instruire (PO)
1. Quels sports ajouter en premier (natation, ski de fond, autre) et sont-ils dans la cible de l'appli ?
2. Pour chacun : prise possible pendant l'effort ? sinon, que prescrire avant / après ? hydratation et sodium (sudation, température de l'eau) ; contenant ; méthode de calcul (effort perçu, puissance).
3. Correspondance avec les types de séances Intervals.icu (`Swim`, `NordicSki`…).

## Critères d'acceptation (à préciser après l'étude)
- [ ] Règles métier écrites dans `docs/besoins.md` et validées par le porteur.
- [ ] Les caractéristiques nécessaires ajoutées au catalogue (083) et transmises au moteur (échéancier, hydratation).
- [ ] Le sport apparaît partout (onboarding, profil, séance, historique, Intervals.icu) avec libellé et icône originale.
