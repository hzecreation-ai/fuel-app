# BUG-198 — Tests de disposition « à 200 % » sans rendu `NATIVE` : vérifications vides de sens

- **Statut** : ouvert (07/12/2026, revue et QA de la vague 6, recensement demandé par le chef de projet) — non corrigé
- **Gravité** : mineure (tests seulement ; aucun défaut visible trouvé dans l'appli). Gêne : une régression de mise en page (texte coupé, liens qui ne s'empilent plus, valeur hors écran) passerait ces tests sans être vue.
- **Lié à** : ticket 107 (constat du développeur, CA1), `docs/tests.md` § 1.2 (règle « Mesures de texte en rendu `NATIVE` ») et § 111

## Constat
En mode graphique par défaut de Robolectric (`LEGACY`), le texte est mesuré quasi sans largeur (quelques pixels pour une phrase entière). Toute assertion qui dépend de la largeur du texte (texte entier, mot coupé, ellipse, nombre de lignes, empilement « faute de place ») ne peut donc pas échouer. Seules les classes ou méthodes annotées `@GraphicsMode(GraphicsMode.Mode.NATIVE)` (environ 110 annotations aujourd'hui) mesurent le vrai texte.

Les bascules **par seuil de police** (`TileLayout.stacks(fontScale)`, `SessionFormLayout.stacksFields`, liste au-delà de 130 % de l'échéancier, jauges en lignes…) ne dépendent pas des mesures : leurs tests restent valables en `LEGACY`.

## Méthode du recensement (QA, 07/12/2026)
1. Script de lecture des sources (`app/src/test/kotlin`) : méthodes `@Test` avec police agrandie (`@Config(fontScale = …)`, `Density(…, fontScale)`, nom contenant « 200 percent », « 130 percent »…) ou dont le nom annonce un texte entier / non coupé / empilé, **sans** `@GraphicsMode(NATIVE)` sur la méthode ni sur la classe : 66 méthodes, dont une trentaine de faux positifs (« 200 kg », « 1 200 W », séances « whole window »…).
2. Recherche des fichiers qui lisent `TextLayoutResult` / `lineCount` / `isLineEllipsized` sans `NATIVE` : 5 fichiers.
3. Lecture de chaque test restant ; puis exécution des 21 classes candidates avec `NATIVE` forcé pour toute la JVM (`systemProperty("robolectric.graphicsMode", "NATIVE")` ajouté à la main dans `app/build.gradle.kts`, non commité) : 188 tests, **3 échecs**, analysés ci-dessous (aucun n'est un défaut de l'appli).

## Tests concernés (17, plus 1 fragile)

### A. Vides de sens en `LEGACY` (ne peuvent pas échouer) — 14
| # | Fichier | Test | Ce qu'il prétend vérifier | En `NATIVE` |
|---|---|---|---|---|
| 1 | `feature/fueling/SessionCarbsSoftCapAppTest` | `texts are not cut at 200 percent on 360 dp` | Textes du plafond conseillé ni coupés ni débordants à 200 % | **Échoue** (« déborde en hauteur ») : défaut du banc, 5 blocs longs dans une `Column` sans défilement sur 780 dp ; **vert** sur un écran de 4000 dp ⇒ aucun mot coupé dans l'appli |
| 2–6 | `feature/home/HomeSessionsQaTest` | `list at 200 percent reads whole on 360 dp, light` / `, dark`, `calendar at 200 percent reads whole on 360 dp, light` / `, dark`, `the detail reads whole at 200 percent, dark` | Accueil et détail Intervals.icu lisibles en entier à 200 % (rien de rogné, aucun mot coupé, rien hors écran) | Vert. La partie « accessibilité » (`assertAccessible`) garde son sens ; la partie « texte entier » est vide en `LEGACY` |
| 7–11 | `feature/home/HomeSessionsQaTest` | mêmes cas à 100 % (`list…`, `calendar…` clair / sombre, `the detail reads whole at 100 percent`) | Idem à 100 % sur 360 dp | Vert. Même défaut, hors « 200 % » mais même cause |
| 12 | `feature/live/LiveDueCardScreenTest` | `delay beyond one hour stays on one line on a 360 dp screen` | « −1:05:00 » sur une seule ligne | Vert ; en `LEGACY`, `lineCount == 1` toujours vrai |
| 13 | `feature/live/LiveDueCardScreenTest` | `long product label and many waiting intakes keep the title and the badge` | Titre « À prendre » sur une seule ligne malgré un long libellé | Vert ; même remarque |
| 14 | `feature/session/ResultScreenTest` | `CA5 detail values are right aligned and stay on screen at 200 percent` | Valeurs du détail alignées à droite et dans l'écran | Vide **dans les deux modes** : `getBoundsInRoot()` est rogné à la racine, donc toujours `<= rootWidth` ; l'alignement à droite n'est pas vérifié |

### B. Partiellement significatifs — 3
| # | Fichier | Test | Ce qu'il prétend vérifier | Ce qui manque |
|---|---|---|---|---|
| 15 | `feature/home/PlanProductsSettingTest` | `200 percent font on 360 dp keeps every chip inside its row, nothing lost (CA6)` | Pastilles dans leur rangée, compte « +N » juste | En `LEGACY`, pastilles masquées par rangée `[0, 0, 4]` (plafond de nombre seulement) ; en `NATIVE` `[1, 2, 5]` : le repli **par manque de place** n'est exercé qu'en `NATIVE`. Vert dans les deux modes |
| 16 | `feature/session/ResultScreenTest` | `BUG-117 at 200 percent the health warning stays before the totem` | Avertissement chaleur au-dessus du totem à 200 % | L'ordre vertical a un sens en `LEGACY` ; en `NATIVE` le test **échoue** à tort : `getBoundsInRoot()` rend un rectangle vide pour le totem sous le pli. Positions non rognées en `NATIVE` : avertissement 1308–2021 px, totem à partir de 2057 px ⇒ l'appli est conforme |
| 17 | `feature/fueling/FuelingJScreenTest` | `at 200 percent the gauges are in lines and scroll with the plan (CA5)` | Jauges « en lignes » à 200 % | Vérifie seulement la présence après défilement, pas la disposition en lignes (comparer avec `HistoryJScreensTest` CA7, largeur ≥ 300 dp) |

### C. Fragile, hors « 200 % » (signalé par l'exécution en `NATIVE`) — 1
- `feature/session/ResultScreenTest` — `CA6 save, then saved without compose is disabled, link opens the detail` : en `NATIVE`, le clic sur « Plus de détail » tombe hors de l'écran (pas de `performScrollTo`) et `onDetail` n'est pas appelé. Le test ne passe que parce que tout tient à l'écran en `LEGACY`.

### Vérifiés significatifs (pas de correction)
Bascules par seuil : `ScheduleTimelineJTest` (130 %), `ScheduleTimelineTest`, `ScheduleTimelineLayoutQaTest` (géométrie pure), `SessionFormJScreenTest` CA4 (2), `SessionFormLayoutTest`, `FeedbackJScreenTest` (empilement par seuil, hauteurs minimales), `FeedbackScalesTest`, `FeedbackScalesQaTest`, `HistoryJScreensTest` CA7, `ResultScreenTest` CA4, `NutrientKitTest` / `NutrientKitQaTest` (seuils), `RowSplitTest`, `MethodAboutQaTest` (cibles minimales, défilement) ; tests de comportement « à 200 % » de `FeedbackClearScreenTest`, `FeedbackDeleteScreenTest`, `FeedbackPartialScreenTest`.

## Attendu
Un test qui annonce « texte entier », « sur une ligne », « empilé faute de place » ou « dans l'écran » échoue si la mise en page le contredit.

## Proposition de correction
1. Ajouter `@GraphicsMode(GraphicsMode.Mode.NATIVE)` aux classes `SessionCarbsSoftCapAppTest` (ou à la seule méthode), `HomeSessionsQaTest`, `LiveDueCardScreenTest`, `PlanProductsSettingTest`, `ResultScreenTest`, `FuelingJScreenTest`.
2. Réparer les bancs révélés par `NATIVE` : écran haut (`h2400dp`) ou `verticalScroll` dans `SessionCarbsSoftCapAppTest` ; positions **non rognées** (`getUnclippedBoundsInRoot()` ou l'aide `layout()` déjà présente) dans `ResultScreenTest` BUG-117 et CA5, plus l'alignement à droite de CA5 (`value.right` ≈ bord droit du contenu) ; `performScrollTo()` avant le clic de CA6.
3. `FuelingJScreenTest` CA5 : vérifier la disposition en lignes (largeur de chaque jauge ≥ 300 dp, comme `HistoryJScreensTest` CA7).
4. Contre-épreuve pour chaque test réparé : forcer la mauvaise disposition (texte rogné, `maxLines = 1`, ordre inversé) et constater l'échec, comme au § 111.
5. Garde-fou (facultatif, à trancher par l'architecte) : un fichier de test qui lit `TextLayoutResult` / `lineCount` / `isLineEllipsized` ou qui vérifie des positions avec une police agrandie porte `@GraphicsMode(NATIVE)` ; ou `NATIVE` pour toute la JVM de test (`systemProperty` dans `app/build.gradle.kts`), à mesurer d'abord sur la suite complète (durée, tests qui changent de résultat).

**Taille estimée : S** (une demi-journée) pour les points 1 à 4 ; **M** si l'on passe toute la suite en `NATIVE` (passage complet à mesurer et bancs à réparer au cas par cas).
