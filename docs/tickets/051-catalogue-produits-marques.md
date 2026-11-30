# Ticket 051 — Catalogue de vrais produits de marque, avec recherche

- **Statut** : **version future (V2)** — idée du porteur (30/11/2026), à ne pas planifier pour la V1
- **Taille** : L (données, licences, recherche, mises à jour)
- **Dépendances** : 012, 027 et 029 (produits, génériques et modèles), 032 (icônes), 049 (stock)

## Idée (porteur)
Un **vrai catalogue de produits d'effort**, avec de vraies marques et leurs vrais produits (gels, barres, boissons, pastilles…).
- Pour ajouter un produit, l'athlète **cherche dans le catalogue en tapant du texte**. La recherche porte sur **toutes les informations du produit** : marque, nom, parfum, dosage, glucides, sodium, caféine, type…
- Le produit choisi est copié dans ses produits personnels, avec ses valeurs nutritionnelles. Il reste modifiable, comme une copie de générique au ticket 027.
- **L'icône de la marque** s'affiche avec le produit.

## Points à instruire avant de planifier
1. **Source et fiabilité des données** : saisie par l'équipe, base ouverte (Open Food Facts ?), fichier fourni par les marques ? Il faut une date de vérification par produit, un signalement « valeurs à vérifier sur l'emballage », et une procédure de mise à jour du catalogue.
2. **Droits sur les marques et les logos** : les noms de marque sont factuels, mais **les logos sont des marques déposées**. Il faut l'autorisation des marques ou une licence avant d'afficher leurs icônes, ce que l'appli ne fait pas aujourd'hui (icônes originales, ticket 032). Rien n'est à reprendre d'une appli existante (règle de CLAUDE.md : ni nom, ni design, ni textes de Bike Fuel).
3. **Distribution** : catalogue embarqué dans l'appli (hors ligne, ENF-2) ou téléchargé, taille, fréquence de mise à jour, et ce qui se passe quand un produit change de recette.
4. **Recherche** : plein texte tolérante (accents, fautes de frappe, recherche par valeur comme « 40 g », « caféine »), rapide sur l'appareil.
5. **Rapport avec l'existant** : génériques (029), favoris, stock (049), proposition de plan (BUG-042, 050).
6. **Confidentialité** : aucune donnée de l'athlète envoyée pour chercher dans le catalogue, si celui-ci est embarqué.

## Critères d'acceptation (à préciser lors de la planification)
- [ ] Décisions sur la source des données, les droits des logos et la distribution (ADR).
- [ ] Recherche sur tous les champs du produit, en hors ligne.
- [ ] Ajout d'un produit du catalogue à ses produits personnels, modifiable.
