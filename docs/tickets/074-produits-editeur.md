# Ticket 074 — Produits J (2/2) : éditeur de produit

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 073 (même fichier), 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.13 (éditeur) ; tickets 012, 029, 032, 035, 049, 052
- **Parallélisme** : en même temps que les autres écrans, sauf 073.

## Objectif
L'éditeur de produit avec les composants de J : type en choix groupé, champs habillés, aperçu de la pastille en tête, paire « Supprimer » + « Enregistrer ».

## Périmètre
- `ProductsScreens.kt` (partie éditeur et stock), `ProductIconPicker.kt` : `ChoiceGroup` du type ; `FuelTextField` / `FuelNumberField` (nom, valeurs par unité, stock) ; aperçu `ProductIconBadge` en tête ; grille d'icônes et choix de l'accent (citron par défaut, bleu canard, prune, ardoise — Q4) avec le kit ; dialogue d'ajout au stock ; paire « Supprimer » (`Danger`, si le produit existe, avec confirmation) + « Enregistrer » en `FloatingBottomAction`.

## Critères d'acceptation
- [ ] CA1 : erreur de borne sous le champ (contour + icône + phrase) ; « Enregistrer » indisponible tant que la saisie est invalide (règle actuelle).
- [ ] CA2 : le champ actif reste visible au-dessus du clavier et du bouton flottant.
- [ ] CA3 : l'aperçu reflète la forme du nutriment principal et l'accent choisis.
- [ ] CA4 : suppression avec confirmation ; modifications non enregistrées protégées au retour ; BUG-055 (enregistrement après changement d'écran) toujours couvert.
- [ ] CA5 : à 200 %, champs côte à côte empilés, aucun libellé tronqué.

## Tests existants impactés
`ProductFormTest`, `ProductFormByTypeTest`, `ProductFormIconTest`, `ProductQaTest` : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : création d'un gel, modification avec erreur, choix de l'icône → `docs/captures/074-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
