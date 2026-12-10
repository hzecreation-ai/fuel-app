# Ticket 032 — Nouveau champ « icône » pour les produits

- **Statut** : terminé — fusionné dans develop (PR #17, 29/11/2026) ; demande du porteur (29/11/2026)
- **Taille** : S/M
- **Dépendances** : 012/027/029 (produits), 013 (composition), 031 (accueil)

## Besoin (porteur)
Ajouter à chaque produit un champ **icône**, choisi dans une **liste proposée**, pour que l'utilisateur reconnaisse ses produits d'un coup d'œil, à force d'habitude, uniquement par leur icône.

## Critères d'acceptation
- [x] CA1 : champ « Icône » dans l'éditeur de produit : grille d'icônes proposées (originales, cohérentes avec la palette : gel, flasque, barre, gaufre, boisson/bidon, pastille/sel, banane/fruit, compote, bonbon/pâte de fruit, caféine…) avec, si utile, quelques **couleurs** d'accent pour distinguer deux produits du même type.
- [x] CA2 : valeur par défaut = icône du type de produit (029) ; les modèles génériques ont une icône par défaut.
- [ ] CA3 : l'icône du produit est affichée partout où le produit apparaît : liste des produits, composition du ravito, horaires, frise (030), blocs de séance de l'accueil (031), séance en cours (015). — **fait pour liste, composition et horaires** ; frise (030), accueil (031) et séance en cours (015) réutiliseront `ProductIconBadge` dans leurs tickets.
- [x] CA4 : persistance : nouvelle colonne nullable (migration Room automatique + schéma exporté + test) ; instantané produit (`ProductSnapshot`) incluant l'icône, anciens instantanés relisibles.
- [x] CA5 : accessibilité minimale (libellé = nom du produit) ; tests (éditeur, affichage, migration).

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **Données (CA4)** : énumérations `ProductIcon` (gel, flasque, barre, gaufre, bidon, pastille, banane, compote, bonbon, caféine, musette « Autre ») et `ProductAccent` (vert, ocre, rouge, ardoise) dans `data/model/Enums.kt`. Colonnes nullables `product.icon` et `product.accent`, base **v5** (la v4 est celle du ticket 028), `AutoMigration(4 → 5)`, schéma `data/schemas/…/5.json` exporté. Convertisseurs Room **tolérants** (un nom inconnu, écrit par une version plus récente ou importé, donne `null` au lieu de planter). `ProductDao.updateEditable` / `ProductRepository.update` enregistrent l'icône et l'accent.
- **Instantané** : `ProductSnapshot` porte `icon` / `accent` (JSON `"icon":"GEL"`, lus par nom ; absents ou inconnus ⇒ `null`). `formatVersion` inchangé (champs ajoutés avec défaut, comme `fructoseRatio` au ticket 012). Les anciens instantanés se relisent avec l'icône du type.
- **Défaut (CA2)** : `null` = icône du type (`ProductIcon.defaultFor` : gel → sachet, barre → barre, boisson → bidon, pastille de sel → gélule, aliment → banane, autre → musette), exposée par `displayIcon` sur l'entité, l'instantané et le formulaire. Les modèles génériques n'ont pas d'icône enregistrée : ils affichent celle de leur type (identique sur une base ancienne ou neuve, sans migration de données). Sans choix explicite, l'icône suit un changement de type dans l'éditeur.
- **Éditeur (CA1)** : sections « Icône » (grille de 11 cases) et « Couleur de l'icône » (4 cases) avant « Favori » (`ProductIconPicker.kt`) ; case sélectionnée = cadre épais (pas seulement la couleur) ; cases de 56 dp.
- **Icônes** : 11 dessins vectoriels **originaux** (`app/src/main/res/drawable/ic_product_*.xml`, formes simples dessinées pour l'appli, aucune reprise d'une autre appli ni d'une bibliothèque d'icônes).
- **Composable réutilisable** : `ProductIconBadge(icon, accent, contentDescription, modifier, size, tint)` + surcharges `ProductIconBadge(ProductEntity)` et `ProductIconBadge(ProductSnapshot)` (`app/…/ui/components/ProductIconBadge.kt`). Pastille ronde teintée de l'accent (couleurs de `LocalFuelPalette`, clair/sombre) ; `tint` permet d'imposer une couleur (ex. séance en cours sur fond noir). Propriété sémantique `ShownProductIcon` pour les tests UI.
- **Affichage (CA3)** : liste des produits (en tête de ligne), composition du ravito (lignes du plan et liste « Ajouter un produit »), horaires (icônes des produits de chaque prise, 3 au plus, et choix du produit dans « Ajouter une prise »).
- **Accessibilité minimale (CA5)** : pastille libellée par le nom du produit ; cases de la grille libellées « Icône : Gel », « Couleur : Ocre » ; cibles ≥ 48 dp.

### Points à valider (PO / porteur / designer)
- **Ambre exclu des accents** : réservé à la « prochaine prise » (principes validés) ; accents = vert (défaut), ocre, rouge (couleur d'erreur réutilisée, à confirmer), ardoise.
- Dessins à faire relire par le designer UX (captures : voir « Comment tester »).
- Export/import (017) : à prévoir pour ces deux colonnes quand le ticket sera fait.

### Comment tester
- Auto (JBR 21 d'Android Studio, cf. `docs/tests.md`) : `./gradlew spotlessCheck lint test assembleDebug`. Tests ajoutés : `data/…/db/ProductIconTest` (migration 4 → 5 avec produits et instantané v4, stockage/modification/effacement, instantané JSON, noms inconnus, défaut par type), `app/…/products/ProductFormIconTest` (défaut et changement de type, enregistrement, réouverture, état sauvegardé), `ProductIconScreenTest` (présélection, choix icône + couleur enregistrés, cases ≥ 48 dp, liste), `app/…/fueling/ProductIconDisplayTest` (composition + instantané enregistré, horaires).
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*ProductIconCaptureTest"` ⇒ `032-icones-clair.png`, `032-icones-sombre.png` (non versionnées).
- Manuel : Produits → Ajouter → Gel : l'icône « Gel » est présélectionnée ; choisir « Caféine » et « Ocre », enregistrer ; la liste montre la pastille ocre. Composer le ravito : la pastille apparaît dans « Ajouter » et sur la ligne du plan ; Horaires : sur chaque prise. Un produit existant (avant mise à jour) garde l'icône de son type.

## QA (29/11/2026)

Worktree de revue sur `1b283d3` ; `./gradlew spotlessCheck lint test assembleDebug` (JBR 21) **vert**, tests 032 du développeur verts. Plan de test : `docs/tests.md` § 16.

| CA | Verdict | Preuve |
|---|---|---|
| CA1 | OK | grille de 11 icônes originales + 4 couleurs ; sélection par cadre épais ; `ProductIconScreenTest`, QA-IC04 ; captures clair/sombre relues |
| CA2 | OK | défaut par type, suit le type tant qu'aucun choix (QA-IC04), génériques et modèles sans icône enregistrée (QA-IC06), ancien produit ouvert sans « modification » parasite (QA-IC05) |
| CA3 | OK (périmètre réduit) | liste, composition (« Ajouter » + lignes du plan), horaires (≤ 3 pastilles par prise, QA-IC07) ; frise 030, accueil 031, séance en cours 015 : hors de ce ticket |
| CA4 | OK | migration 4 → 5 avec base réaliste (QA-IC01) et chaîne 1 → 5 (QA-IC02) ; noms inconnus en base et en JSON tolérés (QA-IC03) ; anciens instantanés relus avec l'icône du type |
| CA5 | OK | pastilles libellées du nom du produit, cases « Icône : … » / « Couleur : … », cases 56 dp (≥ 48) |

Tests ajoutés : `data/src/test/kotlin/app/fuel/data/db/ProductIconQaTest.kt` (3), `app/src/test/kotlin/app/fuel/feature/products/ProductIconQaTest.kt` (4).

Aucun bug bloquant. Remarques :
- Captures sombres (`ProductIconCaptureTest`) : titres et aides noirs sur fond sombre, artefact du banc (`background` sans `Surface`) — l'écran réel n'est pas concerné, mais la capture induit en erreur pour la relecture designer ; corriger le banc avec un `Surface`.
- Le correctif de BUG-031 devra aussi répercuter l'icône et l'accent dans un plan non enregistré.
- Non vérifié : émulateur / appareil réel.
