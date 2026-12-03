# BUG-101 — Google Sans Flex : l'espace fine des milliers (U+202F) se voit à peine (« 1 500 mL » lu « 1500 mL »)

- **Statut** : fusionné dans develop (03/12/2026), recette à faire — statut précédent : revue + QA favorables (03/12/2026), sous réserve du contrôle sur S25 (CA8)
- **Gravité** : mineure (aucune erreur de lecture du nombre : le séparateur décimal est la virgule ; c'est un défaut de lisibilité et de conformité au §1.3)
- **Lié à** : `docs/design/024-j-specs.md` §1.3 (« Milliers : espace fine insécable »), tickets 058 à 060 (composant de chiffre), 063 (accueil)

## Étapes
1. Branche 057, accueil avec une séance planifiée et une boisson de 500 mL × 3.
2. Regarder le badge « 1 500 mL » (capture `057-accueil-clair-200-apres.png`, aussi à 100 %).

## Attendu
Les milliers séparés visiblement (§1.3).

## Obtenu
Le format français (`NumberFormat`) produit U+202F. Dans Google Sans Flex, ce caractère fait 225 / 2000 em (environ la moitié de Roboto) : « 1 500 mL » se lit presque « 1500 mL », surtout en graisse 800.

## Pourquoi pas corrigé au 057
Le fichier de police ne doit pas être modifié (ADR 009 J2) et le caractère vient du format de la langue, partagé par tous les écrans. Remplacer U+202F partout serait un changement transversal sans maquette.

## Pistes (designer)
- Dans le composant de chiffre du kit (058 à 060) : remplacer U+202F par U+00A0 (espace insécable normale, plus large) à l'affichage, ou ajouter un `letterSpacing` local autour du séparateur.
- Ou accepter le dessin de la police (ne rien faire) et retirer la phrase du §1.3.

## Suite (développeur, ticket 059, 01/12/2026)
Première piste appliquée dans les chiffres du kit de 059 (`NutrientBadge`, `ShapeGauge`) : U+202F remplacée par U+00A0 à l'affichage (`NutrientKit.widenThousands`, testé). Les écrans qui adoptent ces composants en profitent ; les autres textes ne changent pas. Statut du bug à décider par le designer après la revue de 059.

## Décision du designer (03/12/2026)
**Solution retenue : généraliser l'espace insécable normale U+00A0 comme séparateur des milliers, posée à la source par le formateur commun.** Ni U+202F (trop étroite dans Google Sans Flex : on lit « 1500 »), ni `letterSpacing` local (dépend du style et du composant, invisible hors du kit), ni « ne rien faire » (en plein effort, « 1500 mL » contre « 150 mL » se confondent d'un coup d'œil : le séparateur visible aide à compter les chiffres).

### Règle exacte
1. **Quels nombres** : toute quantité affichée en lecture (texte, badge, jauge, total, étape de calcul, écart, historique), quelle que soit l'unité (mL, mg, g, kcal, kJ, W, m…).
2. **Seuil** : dès **1 000** (valeur absolue ≥ 1 000 de la partie entière) : « 1 000 », « 1 500 », « 12 345 ». En dessous, aucun séparateur (« 750 », « 999 »). Groupes de trois chiffres, partie entière seulement ; la partie décimale n'est jamais groupée (« 1 234,5 »).
3. **Caractère** : U+00A0 (espace insécable) entre les groupes. Jamais U+202F, U+2009 (sécable) ni U+2007 (espace de chiffre : trop large avec `tnum`).
4. **Entre le nombre et son unité** : U+00A0, inchangé (« 1 500 mL »).
5. **Exceptions (aucun séparateur)** : heures et durées (« 1:05 », « 1 h 05 »), dates et années, numéros et identifiants, et **champs de saisie** pendant la frappe (le coureur tape « 1500 » ; on n'insère rien sous le curseur). Une fois le champ quitté, la valeur reprise en lecture ailleurs suit la règle.
6. **Où** : un seul endroit. `SessionFormat.number` fixe explicitement le séparateur de groupe à U+00A0 (`DecimalFormatSymbols(Locale.FRANCE).apply { groupingSeparator = ' ' }`), au lieu de dépendre du CLDR (U+202F sur Android récent comme sur la JVM des tests, U+00A0 sur d'anciens Android : le rendu serait variable). `IntervalsStepFormat.number` utilise le même réglage (ou délègue). Aucun autre `NumberFormat` ne doit être créé pour l'affichage.
7. `NutrientKit.widenThousands` reste (idempotent, filet de sécurité pour une chaîne venue d'ailleurs) mais ne doit plus être nécessaire : le développeur peut le garder tel quel.

### Écrans concernés (là où un nombre peut atteindre 1 000)
Accueil (badges et aperçu du plan : eau en mL, sodium en mg), plan / composition (jauges, cibles, écarts), séance en cours (quantités de la prochaine prise, totaux), résultat (fleur, totaux, étapes de calcul : kJ, kcal, mL de sueur, mg de sodium), historique (jauges réalisé / estimé), détail d'une séance Intervals.icu (W, mètres sous 1 km), profil en lecture (concentration en sodium, volumes).

### Critères d'acceptation
- CA1 — `SessionFormat.number(1500.0)` vaut exactement `"1 500"` ; `number(12345.0)` vaut `"12 345"` ; `number(1234.5, 1)` vaut `"1 234,5"` ; `number(999.0)` vaut `"999"` ; `number(-1500.0)` vaut `"-1 500"` (test JVM).
- CA2 — Aucune chaîne produite par `SessionFormat` ou `IntervalsStepFormat` ne contient U+202F ni U+2009 (test JVM sur un échantillon 0 à 1 000 000).
- CA3 — `IntervalsStepFormat.target` d'une cible de 1 200 W rend `"1 200 W"`.
- CA4 — Un test Compose sur l'accueil (boisson de 500 mL × 3) trouve le texte « 1 500 mL » écrit avec U+00A0 aux deux endroits ; idem pour un total du résultat ≥ 1 000.
- CA5 — Recherche dans `app/src/main` : un seul formateur de nombres pour l'affichage (`SessionFormat`, plus le réglage partagé utilisé par `IntervalsStepFormat`) ; aucun `NumberFormat` ou `"%,d"` ailleurs.
- CA6 — Les champs de saisie n'insèrent aucun séparateur pendant la frappe (saisir « 1500 » donne « 1500 » dans le champ).
- CA7 — Heures (« 1:05 »), durées (« 1 h 05 ») et dates inchangées.
- CA8 — Contrôle visuel sur S25, clair et sombre, police à 100 % et 200 % : « 1 500 mL » de l'accueil et le total du résultat montrent un blanc nettement visible entre « 1 » et « 500 » (capture avant / après jointe à la PR).

### Reste au développeur
Régler le séparateur dans `SessionFormat.number` et `IntervalsStepFormat.number` ; vérifier qu'aucune quantité ≥ 1 000 n'est affichée par `toString()` ou un gabarit `%d` sans passer par le formateur ; mettre à jour les tests qui attendent U+202F (ex. `EngineStringsTest` lignes 76 et 83, qui fabriquent l'attendu avec `"%,d"`) ; captures du CA8. `docs/design/024-j-specs.md` §1.3 est mis à jour en conséquence.

## Validation du porteur (03/12/2026)
Décision du designer validée : U+00A0 comme séparateur des milliers dès 1 000, posée dans le formateur commun.

## Réalisation (développeur, 03/12/2026)

### Ce qui a été fait
- **Formateur commun** (`feature/session/SessionFormat.kt`) : `THOUSANDS_SEPARATOR = U+00A0` ; `number()` utilise des `DecimalFormatSymbols(Locale.FRANCE)` dont le séparateur de groupe (U+00A0) et le signe moins (`-`) sont fixés, au lieu du CLDR. Nouveau paramètre `roundingMode` (défaut `HALF_UP`, inchangé pour tous les appelants). C'est désormais le seul endroit de `app/src/main` qui crée un `NumberFormat` (CA5).
- **`IntervalsStepFormat.number`** délègue à `SessionFormat.number(value, decimals, RoundingMode.HALF_EVEN)` : même séparateur, arrondi au pair conservé comme avant (aucun autre changement de rendu). « 1 200 W » (CA3).
- **Audit des nombres ≥ 1 000 affichés sans formateur** (`toString()` sur un arrondi) — corrigés, ils passent par `SessionFormat.number` :
  - séance en cours `feature/live/LiveSessionScreen.kt` : débits (mL/h, mg/h) et cumuls « réalisé / cible » (eau et sodium dépassent couramment 1 000) — **avant : aucun séparateur** (« 7700 / 3000 mg ») ;
  - prochaine prise `feature/live/NextIntakeCard.kt` (glucides, eau, sodium d'une prise) ;
  - notifications `reminders/ReminderNotifications.kt` (glucides cumulés, > 1 000 g possible en ultra), `reminders/LiveReminders.kt` (glucides d'une prise), `reminders/ReminderTexts.kt` (gorgées en mL).
  - Arrondi identique à l'ancien `roundToLong()` pour des valeurs positives (demi supérieur).
- **Textes en dur avec des milliers** (espace normale, donc sécable et coupable en fin de ligne) passés en ` ` : `strings_products.xml` (5 000 mg, 3 000 mL, 10 000 : aides et erreurs du formulaire produit, plafond de stock) et `strings_session.xml` (`method_hydration` : 1 200 mL/h, 1 500 mg/h). L'espace entre nombre et unité de ces textes n'a pas été touchée.
- `NutrientKit.widenThousands` gardé tel quel (filet de sécurité, désormais sans effet sur les chaînes du formateur).
- Inchangés (CA6, CA7) : champs de saisie (`ProductForm.formatNumber`, `ProfileForm`, `SessionForm` : valeur brute sans groupage), heures, durées (`SessionFormat.duration`, `IntervalsStepFormat.duration`, `ReminderPlan`), dates, numéros.
- `NewSessionViewModel` (091) : **non touché**, aucun nombre ≥ 1 000 n'y est mis en forme à la main.

### Tests
- Nouveaux : `feature/session/ThousandsSeparatorTest` (CA1, CA2 sur 0 à 1 000 000 pour les deux formateurs, CA3), `feature/home/HomeThousandsSeparatorTest` (CA4 accueil : « 1 500 mL » avec U+00A0 aux deux endroits, héros et ligne du jour), `ResultScreenTest` « BUG-101 CA4 » (total d'eau ≥ 1 000 du résultat, attendu construit à la main), `ui/components/NumberFieldNoGroupingTest` (CA6), `feature/session/ThousandsSeparatorCaptureTest` (captures, ignoré sans `FUEL_CAPTURES_DIR`).
- Modifiés (attendu U+202F ou espace normale → U+00A0, aucun retiré) : `EngineStringsTest` (`"%,d"` remplacé par `SessionFormat.number`), `FuelingGaugeModelTest` (`thin`), `SessionQaTest` (QA-D01), `ResultScreenTest.figure` (plus de `replace`), `ProductStockScreenTest` (« 10 000 »), `LiveSessionControllerQaTest` Q-LS10 (« 1 234 g glucides », toujours ≤ 40 caractères).

### Captures (CA8, Robolectric, 360 dp, Google Sans Flex embarquée)
`docs/captures/BUG-101-{avant,apres}-{accueil,resultat,seance}-{100,200}-{clair,sombre}.png` (dossier non versionné, à joindre à la PR).
- Accueil et résultat : avant = après au pixel près — ces deux endroits passaient déjà par `widenThousands` (ticket 059). Le correctif les rend sûrs à la source.
- Séance en cours : différence visible (« 7700 / 3000 mg » → « 7 700 / 3 000 mg », « 1100 mg sodium » → « 1 100 mg sodium »).
- **Le contrôle sur S25 réel reste à faire** (aucun appareil branché pendant le développement).

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "*ThousandsSeparator*" --tests "*NumberFieldNoGroupingTest" --tests "*ResultScreenTest"`.
2. Captures : `FUEL_CAPTURES_DIR=<dossier> FUEL_CAPTURES_PREFIX=apres ./gradlew :app:testDebugUnitTest --tests "*ThousandsSeparatorCaptureTest"`.
3. Sur S25 (clair, sombre, police 100 % et 200 %) : accueil avec boisson 500 mL × 3 (« 1 500 mL »), résultat d'une sortie de 4 h (« 1 800 mL au total »), séance en cours avec sodium > 1 000 mg ; saisir « 1500 » dans le volume d'un produit : le champ garde « 1500 ».

### Hypothèses
- Compteurs et identifiants (`%d` : nombre de séances, de prises, de produits, numéro de bidon, version du moteur) restent sans séparateur (règle 5 : numéros) ; FTP (≤ 600 W, plafond du moteur) et g/h d'Intervals.icu restent en `%d` : ils n'atteignent pas 1 000 en pratique.
- `ProductListValues.format` (liste des produits) garde son groupage maison : il produisait déjà U+00A0 et son arrondi (`BigDecimal.valueOf`, 2 décimales) diffère légèrement de `DecimalFormat` ; le faire déléguer est possible mais changerait des arrondis limites. À trancher si la revue veut un seul formateur au sens strict.
- Observation hors périmètre (déjà présente avant) : à 200 %, « 382 mg/h » du résultat se coupe en « mg/ » + « h » (capture `resultat-200`).

### Build (03/12/2026)
`spotlessCheck :app:lintDebug :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` verts ; `:app:testDebugUnitTest` : 2 002 tests, **1 échec hors périmètre** — `OfflineJourneyTest` (« full journey works offline… », attente du texte `weather_error_network`, ligne 209). Il échoue de la même façon **sans les changements de ce ticket** sur la base `origin/docs/decisions-vague3` (vérifié en remisant tout le travail) ; il ne touche aucune mise en forme de nombre. À confier au chef de projet (lien possible avec le ticket 100, horloge commune).

## Revue + QA (03/12/2026)
Tête relue : `d451c3c` (diff `origin/docs/decisions-vague3...HEAD`). Détail : `docs/tests.md` §91.

**Verdict : favorable**, après deux petites corrections faites en QA ; CA8 sur S25 reste à faire.

### Revue
- Règle du designer respectée : U+00A0 fixé dans `SessionFormat.number` (symboles explicites, plus de dépendance au CLDR), dès 1 000, partie entière seulement, rien sous 1 000, négatifs « -1 500 ». `IntervalsStepFormat` délègue en gardant `HALF_EVEN`. Aucun U+202F, U+2009 ni U+2007 produit.
- Aucun arrondi visible modifié : comparaison à l'ancienne implémentation sur environ 25 000 valeurs (Q91-01 à Q91-03).
- Heures, durées, dates, champs de saisie : code non touché (CA6, CA7).
- Tests modifiés par le développeur : attendus U+202F ou espace normale → U+00A0, aucun retiré, intentions conservées.
- `ProductListValues.format` : exception **gardée et justifiée** (même texte que le formateur commun pour toute valeur enregistrée, Q91-04 ; prolonge le format du champ d'édition). Rien à changer.
- Signe moins fixé à « - » : identique à la JVM ; à regarder sur l'appareil avec une température négative.
- Hypothèses du développeur (compteurs, numéros, FTP et g/h d'Intervals.icu en `%d`) : acceptées.

### Corrigé en QA
- **Audit** : le résumé d'un produit (`productSummary` : composition du ravito, choix d'un produit), l'aperçu « par contenant » et l'erreur « tu peux en ajouter N au plus » du stock écrivaient « 1500 mL », « 1200 mg » sans séparateur (`ProductForm.formatNumber`). Passés à `ProductListValues.format` dans `ProductsScreens.kt` (même arrondi, groupage en plus). Test Q91-06.
- **BUG-181** : à 200 %, « Sodium — 382 mg/ » + « h » dans le badge en ligne du résultat. Gluon U+2060 après « / » de l'unité (`NutrientKit.unbreakableUnit`, présentation en ligne de `NutrientBadge`). Trois tests qui cherchaient le texte exact du badge à 200 % construisent l'attendu avec ce filtre (`ResultScreenTest` CA4 et BUG-117, `NutrientKitComposeTest`). Test Q91-07 (vraies coupures de ligne, rendu natif) et Q91-10.

### Bugs
- BUG-181 : corrigé (ci-dessus).
- BUG-182 (ouvert, à décider) : 77 ressources séparent un nombre de son unité par une espace sécable (« 50 » | « % d'humidité » sur le résultat à 200 %). Changement transversal, non fait ici.

### Police 200 % sur 360 dp
Accueil, résultat, séance en cours : aucun nombre coupé, aucun mot coupé, plus de « / » en fin de ligne (Q91-07 à Q91-09). Reste la coupure nombre / unité de BUG-182.

### Build
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : un seul échec, `OfflineJourneyTest` (connu, dépend de l'heure, confié à un autre développeur) ; app 2 012 tests, data 174, engine 478, network 105 ; lint sans nouvel avertissement.

### À vérifier sur S25
Clair et sombre, police 100 % et 200 % : accueil « 1 500 mL » (boisson 500 mL × 3), résultat d'une sortie de 4 h (« 1 800 mL au total », « 382 mg/h » entier, aucun signe visible entre « / » et « h »), séance en cours avec sodium > 1 000 mg, composition du ravito avec une boisson de 1 500 mL ; saisir « 1500 » dans le volume d'un produit (le champ garde « 1500 ») ; une séance à température négative.
