# Ticket 049 — Stock des produits et seuil d'alerte

- **Statut** : à faire — demande du porteur (30/11/2026) ; captures validées par le porteur avant le merge
- **Taille** : M
- **Dépendances** : 012, 027 et 029 (produits), 016 (prises « Pris » en fin de séance), 017 (export et import), 032 (icônes)

## Besoin (porteur)
Dans le menu Produits, l'athlète connaît son **stock** de chaque produit et suit son **réapprovisionnement**.

## Décisions du porteur (30/11/2026)
- **Décompte automatique** : les prises marquées « **Pris** » retirent les unités consommées du stock. Le stock reste corrigeable à la main.
- **Réapprovisionnement** : un **seuil d'alerte par produit** affiche un badge « Stock bas » quand le stock passe sous ce seuil. Pas de liste de courses, ni d'historique des achats, ni d'alerte avant séance pour le moment.

## Critères d'acceptation
- [ ] CA1 : chaque produit personnel a un **stock** (facultatif, en unités ; une boisson se compte en contenants ou doses selon son unité de saisie, ticket 029). Les génériques et modèles n'ont pas de stock.
- [ ] CA2 : l'éditeur de produit permet de saisir le stock et le **seuil d'alerte** (facultatif). Des boutons rapides +1, −1 et « + N » (réception d'un achat) se trouvent sur la fiche ou dans la liste.
- [ ] CA3 : dans la liste des produits, le stock s'affiche sous chaque produit (« 12 en stock »). Le badge « **Stock bas** » apparaît quand stock ≤ seuil, avec du texte : la couleur n'est jamais seule.
- [ ] CA4 : **décompte automatique** quand une prise passe à « Pris » (séance en cours, notification ou montre, fiche de l'historique). On retire la quantité de ce produit dans la prise ; une prise mixte décompte chaque produit. Si la prise repasse à « Pas pris » ou est annulée, le stock est rétabli : aucun double décompte, idempotent. Le stock ne descend jamais sous 0 et l'appli le signale. Un produit sans stock renseigné n'est pas décompté.
- [ ] CA5 : persistance avec une migration Room automatique (schéma exporté, test). Export et import (017) incluent le stock et le seuil ; les anciens fichiers restent importables.
- [ ] CA6 : mode sombre, cibles ≥ 48 dp, textes tutoyés ; tests (décompte, annulation, prise mixte, plancher à 0, migration, import) ; captures `docs/captures/049-*.png` (liste avec stock et « Stock bas », éditeur ; clair et sombre).

## Hors périmètre (pour plus tard)
Liste de courses, historique des achats, alerte avant une séance quand le plan dépasse le stock.
