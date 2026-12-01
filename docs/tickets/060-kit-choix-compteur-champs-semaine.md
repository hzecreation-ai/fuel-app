# Ticket 060 — Kit J (3/3) : choix en groupe, compteur, champs de saisie, bande de la semaine (P3)

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 056, 057
- **Réf.** : ticket 024 ; ADR 009 (R2, J3) ; `docs/design/024-j-specs.md` §2 lignes `ChoiceGroup`, `QuantityStepper`, `FuelTextField` / `FuelNumberField`, `WeekStrip`
- **Parallélisme** : en même temps que 058, 059, 061 et 062.

## Objectif
Créer les composants de saisie de J. Ils remplacent les boutons radio, les puces de filtre, les boutons « − / + » et les champs `OutlinedTextField` des écrans, avec **la même sémantique** pour que les tests existants restent valables.

## Périmètre (nouveaux fichiers dans `ui/components/`)
- `ChoiceGroup` : choix unique en groupe connecté ; option défaut, sélectionnée (tonal + coche ; variante « citron plein » pour le sport), désactivée ; icône facultative ; plusieurs rangées si besoin ; variante à défilement horizontal (filtres). Sémantique : `selectableGroup`, chaque option `selectable` avec rôle `RadioButton` et état sélectionné.
- `QuantityStepper` : « − », compteur « × n », « + » ; « − » désactivé à 0 ; appui long = répétition ; message d'erreur de borne sous la ligne ; descriptions des boutons fournies par l'appelant (les écrans gardent leurs libellés actuels).
- `FuelTextField` / `FuelNumberField` : libellé au-dessus, valeur, unité à droite, aide ou erreur dessous (contour + icône + phrase) ; actif, erreur, désactivé ; options de clavier passées par l'appelant ; base `TextField` Material 3 habillé.
- `WeekStrip` : 7 jours connectés (lettre, numéro, point si séance) ; aujourd'hui, jour avec séance, jour vide, jour sélectionné ; échelle de police plafonnée à 130 % dans le composant ; chaque jour est une cible avec sa description complète (« mardi 2 décembre, 1 séance »).
- Catalogue de captures.

## Hors périmètre
Adoption dans les écrans ; liste des jours et des séances (logique de l'accueil, 064).

## Critères d'acceptation
- [ ] CA1 : `ChoiceGroup` : `assertIsSelected` / `assertIsNotSelected` fonctionnent sur les options, comme sur les puces et boutons radio actuels (test Compose) ; la sélection est visible sans la couleur (coche).
- [ ] CA2 : `QuantityStepper` : « − » désactivé à 0 ; un appui = ±1 ; appui long = répétition ; boutons 48 × 48 dp avec la description fournie (tests Compose).
- [ ] CA3 : champs : l'erreur est donnée par le contour, une icône **et** une phrase ; le libellé du champ reste lu par l'accessibilité (`onNodeWithText(libellé)` trouve le champ) ; hauteur ≥ 56 dp.
- [ ] CA4 : `WeekStrip` : 7 cibles ≥ 44 × 52 dp (cible tactile ≥ 48 dp de haut), aujourd'hui repérable sans la couleur (forme pilule), description complète de chaque jour.
- [ ] CA5 : à 200 % de police : `ChoiceGroup` passe en plusieurs rangées, champs et aides passent à la ligne, aucun texte tronqué (tests `fontScale = 2`) ; `WeekStrip` plafonné à 130 %.
- [ ] CA6 : catalogue en clair et en sombre, 100 % et 200 % → `docs/captures/060-kit-*.png`.

## Tests existants impactés
Aucun (composants nouveaux). Ce ticket fixe la sémantique dont dépendent les tickets d'écran pour garder leurs tests.

## Captures et validation du porteur
Catalogue montré au porteur avec 058 et 059 ; retours notés ici. Pas d'installation nécessaire (aucun écran modifié).
