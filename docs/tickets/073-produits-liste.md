# Ticket 073 — Produits J (1/2) : liste

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 059, 060, 062
- **Réf.** : ticket 024 (Q4, Q10) ; `docs/design/024-j-specs.md` §3.13 (liste) ; planche 2 écran 5 ; tickets 012, 029, 032, 035, 049, 051 ; RAV-1
- **Parallélisme** : en même temps que les autres écrans. 074 attend ce ticket (même fichier `ProductsScreens.kt`).

## Objectif
L'onglet Produits de J : titre et phrase d'aide, sections « Favoris », « Mes produits », « Modèles » en listes segmentées, valeurs par unité précédées de la petite forme de leur nutriment, étoile de favori à droite ; le « + » de la barre ajoute un produit.

## Périmètre (`ProductsScreens.kt`, partie liste et choix du type)
- Titre d'onglet + phrase d'aide (« Mets en favori ceux que tu emportes : « Proposer un plan » s'en sert. ») ; trois sections en `SegmentedGroup` ; ligne : `ProductIconBadge` (forme du nutriment), nom, type et précision, valeurs par unité (fleur 40 g, arche 500 mL, gemme 350,5 mg), stock si renseigné (049), étoile (cible 48).
- « Mes produits » vide : ligne en pointillé « Crée ton premier produit ».
- Choix du type (029), ouvert par le « + » de la barre (062) ou la ligne vide : composants du kit.
- Un modèle ne se modifie pas : un appui crée une copie (inchangé).

## Critères d'acceptation
- [ ] CA1 : favori = étoile pleine + description « Retirer des favoris » (et inversement) ; cible ≥ 48 dp.
- [ ] CA2 : deux produits du même type restent distincts (nom toujours affiché, 027).
- [ ] CA3 : valeurs par unité complètes, sans ellipse, y compris à 200 %.
- [ ] CA4 : la dernière ligne n'est pas cachée par la barre flottante.
- [ ] CA5 : parcours inchangés : création par type, copie d'un modèle, ouverture d'un produit (tests existants verts).

## Tests existants impactés
`ProductQaTest`, `ProductIconQaTest`, `ProductDuplicateNavigationTest`, `ProductIconCaptureTest`, tests du 029 / 049 : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : liste complète, « Mes produits » vide, choix du type → `docs/captures/073-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
