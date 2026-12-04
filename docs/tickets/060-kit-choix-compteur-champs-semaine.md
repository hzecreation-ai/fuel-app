# Ticket 060 — Kit J (3/3) : choix en groupe, compteur, champs de saisie, bande de la semaine (P3)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA faites (01/12/2026), favorable ; BUG-106 ouvert (mineur)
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
- [x] CA1 : `ChoiceGroup` : `assertIsSelected` / `assertIsNotSelected` fonctionnent sur les options, comme sur les puces et boutons radio actuels (test Compose) ; la sélection est visible sans la couleur (coche).
- [x] CA2 : `QuantityStepper` : « − » désactivé à 0 ; un appui = ±1 ; appui long = répétition ; boutons 48 × 48 dp avec la description fournie (tests Compose).
- [x] CA3 : champs : l'erreur est donnée par le contour, une icône **et** une phrase ; le libellé du champ reste lu par l'accessibilité (`onNodeWithText(libellé)` trouve le champ) ; hauteur ≥ 56 dp.
- [x] CA4 : `WeekStrip` : 7 cibles ≥ 44 × 52 dp (cible tactile ≥ 48 dp de haut), aujourd'hui repérable sans la couleur (forme pilule), description complète de chaque jour.
- [x] CA5 : à 200 % de police : `ChoiceGroup` passe en plusieurs rangées, champs et aides passent à la ligne, aucun texte tronqué (tests `fontScale = 2`) ; `WeekStrip` plafonné à 130 %.
- [x] CA6 : catalogue en clair et en sombre, 100 % et 200 % → `docs/captures/060-kit-*.png`.

## Tests existants impactés
Aucun (composants nouveaux). Ce ticket fixe la sémantique dont dépendent les tickets d'écran pour garder leurs tests.

## Captures et validation du porteur
Catalogue montré au porteur avec 058 et 059 ; retours notés ici. Pas d'installation nécessaire (aucun écran modifié).

## Réalisation (développeur, 01/12/2026)

### Composants (nouveaux fichiers de `app/src/main/kotlin/app/fuel/ui/components/`)
- `ChoiceGroup.kt` : `ChoiceGroup(options, selected, onSelect, variant = Tonal | Prominent, layout = Wrap | Scroll)`, `ChoiceOption(value, label, icon?, enabled)`. Option choisie : couleur **et** coche (`ic_choice_check`), en pilule ; extrémités du groupe à 24 dp, coins intérieurs à 8, écart 4. `Prominent` = couleur d'action pleine (citron en sombre, charbon en clair) pour le sport. Désactivée : 38 %. 48 dp de haut (56 avec icône), ≥ 48 dp de large. Sémantique : `selectableGroup`, chaque option `selectable` de rôle `RadioButton`.
  - `Wrap` : mise en page maison (`WrappingRows`) : chaque option garde au moins sa largeur naturelle (libellé sur une ligne), la place restante est partagée, une option qui ne tient plus passe à la rangée suivante. Règle pure dans `ChoiceGroupModel.kt` (testée en JVM). `FlowRow` avec poids a été écarté : il coupait les mots (« Aujourd'/hui », « Demai/n ») à 100 %.
  - `Scroll` : une rangée qui défile (filtres de l'historique).
- `QuantityStepper.kt` : deux variantes, `QuantityStepper(count: Int, …)` (compteur « × n », « − » désactivé à 0) et `QuantityStepper(countText, canDecrement, …)` pour les quantités déjà formatées par l'écran (« × 1,5 », « 500 mL », cas du ravito). Boutons 48 × 48 dp de rôle `Button` avec la description de l'écran ; appui = ±1 au relâcher (un défilement parti du bouton l'annule) ; appui long : répétition après 400 ms puis toutes les 100 ms, arrêt au relâcher ou quand le bouton se désactive. `error` : compteur en corail + icône + phrase sous la ligne ; `incrementEnabled` pour la borne haute.
- `FuelTextField.kt` : `FuelTextField` / `FuelNumberField` (chiffres `figureSmall`, clavier décimal par défaut) : libellé au-dessus de la valeur, unité à droite, aide ou erreur dessous ; fond `surfaceContainerHigh`, **coins 16 dp** (remarque de la QA du 057 réglée), ≥ 56 dp ; actif : contour 2 dp couleur d'action ; erreur : contour corail + icône `ic_field_error` + phrase + état `error` de la sémantique ; désactivé : 38 %. Options et actions du clavier passées par l'écran. `FieldMessage` (aide / erreur) partagé avec le compteur.
- `WeekStrip.kt` + `WeekStripModel.kt` : `WeekStrip(days: List<WeekStripDay>, today, selected?, onDayClick?)`. Aujourd'hui en pilule (citron / charbon), jour avec séance en tonal + point, jour vide en carte, jour choisi entouré (2 dp) et `selected`. Cellule 44 × 52 dp à 100 %, échelle de police plafonnée à 130 % dans le composant. Chaque jour est lu en entier : « aujourd’hui, mardi 1er décembre, 1 séance », « jeudi 3 décembre, aucune séance ».
  - **Bande interactive** (décision du porteur au 064) : avec `onDayClick`, chaque jour **qui a une séance** devient un bouton qui rend sa date ; sa cible fait au moins 48 dp de large (centrée sur la cellule dessinée, qui peut faire 44) et 52 de haut. Le défilement jusqu'aux séances reste au 064.
- Ressources : `res/values/strings_kit_inputs.xml` (compteur, descriptions des jours), `res/drawable/ic_choice_check.xml`, `ic_field_error.xml`, `ic_stepper_remove.xml` (pictogrammes Material, Apache 2.0 ; « + » réutilise `ic_add`).
- Aucune couleur en dur (palette du thème), dimensions par `FuelDimens` / `FuelShapes` ; les valeurs propres à un composant sont nommées dans son objet `…Defaults` (cellule 44 × 52, point 6 dp, contour 2 dp, compteur ≥ 40 dp, délais de répétition, 38 %). Aucun écran, ViewModel, thème ni `FuelApp.kt` modifié.

### Tests (`app/src/test/kotlin/app/fuel/ui/components/`)
- `ChoiceGroupModelTest`, `WeekStripModelTest` (JVM) : rangées et largeurs, lettres, dates lues (dont « 1er »), état du jour, jour appuyable.
- `KitInputsTest` (Robolectric) : CA1 (`assertIsSelected` / `assertIsNotSelected`, rôle `RadioButton`, groupe, une seule coche qui suit la sélection, option désactivée, filtres), CA2 (±1, « − » désactivé à 0, appui long qui répète puis s'arrête, arrêt à 0, 48 × 48, descriptions, erreur), CA3 (champ trouvé par son libellé, saisie, ≥ 56 dp, état d'erreur + phrase, désactivé), CA4 (7 descriptions, ≥ 44 × 52, ≥ 48 de large quand interactif, appui → date, jour vide sans bouton, `selected`), audit d'accessibilité minimale du catalogue en clair et en sombre.
- `KitInputsLargeFontTest` (graphisme natif, 360 dp, 200 %) : CA5 (catalogue sans texte tronqué, débordant ni coupé ; choix en plusieurs rangées ; libellé et aide du champ sur plusieurs lignes ; bande de même hauteur à 200 % qu'à 130 %, 52 dp à 100 %).
- `KitInputsCaptureTest` + `KitInputsCatalog` : captures (CA6), ignoré sans `FUEL_CAPTURES_DIR`.
- Suite complète verte : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` ; 1 135 tests `:app`, 0 échec (63 ignorés, captures et tests déjà ignorés). Lint : aucune remarque sur les fichiers du ticket.

### Captures (dossier `docs/captures/`, ignoré par git)
`060-kit-{clair,sombre,clair-200,sombre-200}.png` (360 dp). Commande : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*KitInputsCaptureTest"`.

### Hypothèses et écarts
- **Champ sur `BasicTextField`** (le moteur des `TextField` Material 3) avec un habillage maison, et non sur `TextField` : en Material 3 1.4, le libellé au-dessus (`TextFieldLabelPosition.Above`) n'existe que pour la variante `TextFieldState`, alors que les écrans travaillent avec des `String`. Libellé, unité, aide et erreur sont dans la décoration du champ, donc `onNodeWithText(libellé)` trouve le champ comme avec `OutlinedTextField`.
- Libellé placé **dans** le bloc du champ, au-dessus de la valeur (comme le champ « Facteur d'intensité » de la planche 2), ce qui tient dans 56 dp ; à confirmer par le designer.
- Contour au repos : aucun (fond seul, comme la spécification) ; seuls l'état actif et l'erreur ont un contour.
- Un jour vide de la bande n'est pas appuyable (rien vers quoi défiler) ; à revoir au 064 si le porteur préfère.
- « Deux champs côte à côte s'empilent » et « le compteur passe sous le nom du produit » relèvent de la mise en page de l'écran (tickets 066, 074, 075).

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.components.*"`.
2. Captures : commande ci-dessus, puis regarder `docs/captures/060-kit-*.png` (clair, sombre, 200 %).
3. Pas d'installation nécessaire : aucun écran ne les utilise encore.

## Revue + QA (01/12/2026)

**Verdict : favorable au merge**, avec un défaut mineur fiché (BUG-106) qui ne bloque pas : aucun écran n'utilise encore `selected` de la bande ; à régler avant ou pendant le 064.

### Revue
- Conforme au §2 de `024-j-specs.md` (états, hauteurs 48/56, cellule 44 × 52, contour 2 dp, plafond 130 %, coins 16 du champ, fond `surfaceContainerHigh`) et à l'ADR 009 : aucune couleur en dur, jetons `FuelDimens` / `FuelShapes`, valeurs propres dans les objets `…Defaults`, règles pures testées en JVM (R3).
- Garde-fou 061 : compatible. Les composants sont dans `ui/components/`, hors du périmètre scanné (`feature/`) ; fusion d'essai avec develop sans conflit de code, garde-fous verts sur l'arbre fusionné. Seul `docs/tests.md` entrera en conflit textuel trivial en fin de fichier (§50 sur develop, §52 ici) : garder les deux sections.
- Hypothèses de la fiche :
  - champ sur `BasicTextField` : accepté (raison valable en Material 3 1.4). Clavier, action IME, texte indicatif et état d'erreur de la sémantique : vérifiés par test ; sélection du texte (moteur standard de `BasicTextField`) et affichage réel du clavier : non vérifiés (pas d'écran) ;
  - libellé dans le bloc : conforme à la planche 2 ; à confirmer par le designer comme écrit ;
  - jour vide non appuyable : défendable (rien vers quoi défiler) mais **s'écarte de la lettre** de la décision du porteur au 064 (« chaque jour doit offrir une cible d'au moins 48 dp ») ; à faire confirmer au 064 ;
  - mise en page maison des choix en rangées (`WrappingRows`) : correcte, couverte par les tests JVM et 200 % ; les coins ne suivent pas les rangées (remarque visuelle) ;
  - valeurs dans les objets `…Defaults` : compatibles avec le garde-fou 061.
- Code : appui long du compteur propre (annulation au défilement, arrêt quand le bouton se désactive, effet d'appui toujours relâché) ; rien de bloquant.

### QA
Section §52 de `docs/tests.md` (Q-060-1 à Q-060-16). Tous les critères vérifiés : CA1 à CA6 OK. Tests ajoutés : `KitInputsQaTest` (cas limites : aucune sélection, liste vide, IME, texte indicatif, borne haute en appui long, bande non interactive, aujourd'hui choisi, changement de mois), `KitInputsLargeFontQaTest` (200 % extrêmes), `KitInputsContrastQaTest` (contrastes AA de chaque état, clair et sombre).

- Cibles ≥ 48 dp : OK (choix, boutons du compteur, jours appuyables). Contrastes AA : OK sauf contour du jour choisi sur aujourd'hui (**BUG-106**). Police 200 % sur 360 dp : aucun mot coupé.
- Remarques sans fiche : pictogrammes petits à 200 % ; coins du groupe en plusieurs rangées.
- Suite complète verte : appli 1 149 tests (63 ignorés), données 158, moteur 439, 0 échec ; lint sans remarque sur les fichiers du ticket ; APK debug construit.
