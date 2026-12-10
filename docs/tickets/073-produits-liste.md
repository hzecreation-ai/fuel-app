# Ticket 073 — Produits J (1/2) : liste

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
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

## Réalisation (développeur, 02/12/2026)
Branche `feature/073-produits-liste` (partie de `integration/024-etape2`, correctif 803f48a fusionné). Pas de ViewModel, moteur, données ni `FuelApp.kt` modifiés ; l'éditeur (074) n'est pas touché.

### Ce qui est fait
- `ProductsScreens.kt`, partie liste et choix du type :
  - en-tête : titre d'onglet « Produits » (`headlineSmall`, titre) et phrase d'aide ; le bouton « Ajouter un produit » est **retiré** (le « + » de la barre, ticket 062, ouvre le choix du type) ;
  - sections « Favoris », « Mes produits », « Modèles » avec `SectionHeader`, lignes en groupe connecté (`SegmentedItem`, coins selon la place, écart de 4 dp) ; aide des modèles conservée ;
  - ligne : `ProductIconBadge` 44 dp (forme du nutriment principal, règles du PO du 059), nom sans limite de lignes (CA2), « type · précision » (« Modèle », caféine, rapport glucose:fructose), valeurs par unité précédées de la petite forme de leur nutriment (fleur g, arche mL, gemme mg ; forme nommée pour l'accessibilité, taille qui suit la police), stock (049) avec la pastille `StatusPill` « Stock bas » / « Épuisé » ;
  - étoile : bascule de 48 dp, pleine (`accentText`) pour un favori, description « Retirer des favoris : X » / « Ajouter aux favoris : X » (CA1) ; pas d'étoile sur un modèle (029) ; un appui sur un modèle ouvre toujours une copie (inchangé) ;
  - « Mes produits » vide : ligne en pointillé « + Crée ton premier produit » (contour `outline`), qui ouvre le choix du type ;
  - fin de liste : marge `max(16, LocalBottomBarClearance)` (CA4) ;
  - choix du type (`ProductTypeDialog`, aussi utilisé par le ravito) : options en `SegmentedGroup` / `SegmentedItem` avec la pastille du type, bouton « Annuler » `FuelButton` `Text`. Signature inchangée.
- `ProductListValues.kt` (logique pure) : valeurs par unité affichées (glucides sauf pastille de sel à 0 g, volume s'il est positif, sodium s'il est renseigné) et format (virgule, milliers séparés par une espace insécable).
- Kit (`SegmentedGroup.kt`) : surcharge de `SegmentedItem` à **contenu libre** (même surface, marges, hauteur ≥ 56 et règle de l'élément de fin) ; petite modification signalée, testée par `SegmentedItemContentTest`.
- Textes : `res/values/strings_products_list.xml` (valeurs, précision, descriptions de l'étoile).

### Libellés renommés ou retirés
| Ressource | Avant | Après | Tests mis à jour |
|---|---|---|---|
| `products_title` | « Ta bibliothèque de produits. » | « Produits » (même texte que l'onglet) | `FuelAppTest` vise le titre par son rôle (`isHeading`) ; `ProductDuplicateNavigationTest` attend `products_intro` |
| `products_intro` | « Tes gels, barres et boissons… s'en servira. » | « Mets en favori ceux que tu emportes : « Proposer un plan » s'en sert. » | — |
| `products_empty_own` | « Aucun produit personnel pour l'instant. » | « Crée ton premier produit » (ligne cliquable) | — |
| `products_add` | « Ajouter un produit » | **retiré** (bouton remplacé par le « + » de la barre) | `FuelAppTest`, `NavigationShellTest`, `NavigationShellQaTest`, `NavigationShellCaptureTest`, `ThemeColorsCaptureTest`, `AccessibilityAuditTest` attendent `products_intro` ; l'audit ouvre le choix du type par le « + » (`nav_add_product`) ; `ProductsScreenTest` passe par « Crée ton premier produit » |
| `products_favorite_label` | « Favori : X » | **remplacé** par `products_favorite_add` / `products_favorite_remove` | `ProductsScreenTest` |
| `products_open_edit`, `products_open_copy` | libellés d'action de la ligne | **retirés** (la ligne du kit est une surface cliquable sans libellé d'action ; accessibilité minimale) | aucun test ne les utilisait |

Aucun test retiré.

### Tests
- `ProductListValuesTest` (JVM) : ordre et choix des valeurs par type, pastille de sel, volume nul, sodium nul, format décimal et milliers.
- `ProductListScreenTest` (Robolectric, 360 dp) : CA1 (description selon l'état, bascule, cible ≥ 48 dp, pas d'étoile sur un modèle), CA2 (deux gels distincts, type et précision, valeurs, stock), CA3 (à 200 % : aucun texte tronqué, débordant ou coupé dans un mot, sur toute la liste), CA4 (dernière ligne au-dessus de la marge de la barre), ligne vide qui ouvre le choix du type.
- `SegmentedItemContentTest` : la ligne à contenu libre est un seul bouton ≥ 56 dp.
- CA5 : `ProductsScreenTest`, `ProductStockScreenTest`, `ProductIconQaTest`, `ProductDuplicateNavigationTest`, `FuelAppTest`, `NavigationShell*`, `AccessibilityAuditTest` verts.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.products.*" --tests "app.fuel.ui.*"`.
- Sur le téléphone : onglet Produits ; mettre / retirer un favori ; « + » de la barre → choix du type → éditeur ; appui sur un modèle → copie ; supprimer tous ses produits → ligne « Crée ton premier produit » ; police du système à 200 %.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.products.ProductListCaptureTest"` → `docs/captures/073-{liste,vide,choix-type}-{clair,sombre,clair-200,sombre-200}-{avant,apres}.png`.

### Hypothèses
- Rapport des sucres : « glucose:fructose » est trop long pour une ligne à 200 % ; une coupure permise (espace sans chasse) est placée après « glucose: » dans `products_detail_ratio` (le ravito garde `products_summary_ratio`).
- Pastilles « Stock bas » et « Épuisé » : toutes deux `StatusPill` `Below` (jaune, flèche vers le bas), comme la couleur unique d'avant.
- L'aide des « Modèles » garde le texte existant (plus long que celui du rendu), validé au 029.
- Le choix du type reste un dialogue (pas de feuille du bas) ; il change aussi d'aspect dans le ravito, qui l'appelle.
- Captures du choix du type à 200 % : le dialogue est rendu à 100 % (la police agrandie de la capture ne passe pas dans la fenêtre du dialogue) ; le téléphone, lui, applique la police du système.

## Accord du porteur
_À noter ici avant le merge (installation sur le S25)._

## Revue + QA (02/12/2026)
Une seule passe (revue de code et QA), tête `d0e3b8b`. Détail : `docs/tests.md` §61.

**Verdict : vert, sous réserve de l'accord du porteur sur le S25.** Les cinq critères sont vérifiés par des tests ; aucun défaut bloquant.

- **Revue** : périmètre respecté (liste et choix du type, `ProductListValues.kt` pur, une surcharge du kit signalée) ; pas de ViewModel, moteur ni données touchés ; aucune valeur visuelle en dur ajoutée (garde-fou 061 vert) ; kit utilisé (`SegmentedGroup`/`SegmentedItem`, `SectionHeader`, `StatusPill`, `FuelButton`, `ProductIconBadge`) ; états conservés (chargement, « Mes produits » vide, aide des modèles). Libellés renommés et tests mis à jour : raisons justes, aucun test retiré, l'ouverture du choix par le « + » reste couverte.
- **Ajouté en QA** : `ProductListQaTest` (6 tests) — choix du type à 200 % sur 360 dp en clair et en sombre (police réellement agrandie dans le dialogue, aucun texte coupé, tronqué ou débordant ; options et « Annuler » ≥ 48 dp et atteignables ; type et modèle rendus ; sans modèle ⇒ `null`), contrastes AA des couleurs de la liste, coupure de « glucose:fructose » limitée à la liste.
- **Hypothèses du développeur** : acceptées. « glucose:fructose » : coupure après les deux-points seulement, jamais dans un mot, ignorée par un lecteur d'écran. « Stock bas » / « Épuisé » de même couleur : acceptable (le mot fait la différence, pas d'alerte rouge, cohérent avec « prescrire, pas contrôler ») ; au PO de dire s'il veut les distinguer. Dialogue rendu à 100 % sur les captures : le test QA prouve qu'il passe à 200 %.
- **Bugs** : BUG-125 (mineur) — la variante « contenu libre » de `SegmentedItem` est aussi écrite par le 066 (`SegmentedContentItem`), au même endroit : conflit de fusion certain et composant en double ; le second fusionné reprend celle du premier. BUG-126 (mineur, hors 073) — test QA-NS04 du 062 instable (1 échec sur 2 suites complètes).
- **Build** : `spotlessCheck`, `lintDebug` (aucun nouvel avertissement), `assembleDebug` OK ; tests appli 1 269 (71 ignorés), données 158 (1), moteur 439, 0 échec au second passage (le premier : BUG-126).
- **Sur le S25** : visibilité du pointillé de « Crée ton premier produit » en clair (contour décoratif à environ 1,1:1) ; fleur et gemme à 12 dp distinguables ; choix du type (dialogue) avec la police du système à 200 % ; étoile avec des gants ; « + » de la barre ⇒ choix du type ⇒ éditeur ; appui sur un modèle ⇒ copie.
