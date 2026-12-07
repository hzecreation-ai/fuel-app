# BUG-198 — Tests de disposition « à 200 % » sans rendu `NATIVE` : vérifications vides de sens

- **Statut** : corrigé, validé en revue et QA (07/12/2026, `integration/vague7`), à fusionner ; un point à trancher sur la durée (CA2) — statut précédent : en revue (07/12/2026, option B réalisée sur `fix/198-rendu-natif`, voir « Réalisation ») — ouvert le 07/12/2026 (revue et QA de la vague 6)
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

## Mesures du 07/12 (étude, branche `study/198-rendu-natif`, ne pas fusionner)

**Conditions.** Poste local (24 cœurs logiques ⇒ `maxParallelForks` = 4), aucun autre build lourd en parallèle, Robolectric 4.18.1, base `integration/vague6` @ `baaaa3f`. Commande : `./gradlew :app:testDebugUnitTest --rerun --continue --profile`, sources de test déjà compilées ; durée = ligne `:app:testDebugUnitTest` du rapport `--profile`. Mémoire : pic de la somme des *working sets* des JVM « Gradle Test Executor », relevé toutes les 2 s.

**Mécanisme de l'option B.** `graphicsMode=NATIVE` dans `app/src/test/resources/robolectric.properties` est bien lu par Robolectric 4.18.1 (`GraphicsModeConfigurer` → `SingleValueConfigurer` : annotation de méthode, de classe, de paquet, puis propriété `graphicsMode` de `robolectric.properties`, puis propriété système `robolectric.graphicsMode`, défaut `LEGACY`). Une annotation `@GraphicsMode(LEGACY)` sur une classe resterait prioritaire (aucune aujourd'hui).

| Mesure | Passe | Durée de la tâche de test | Durée totale de la commande | Tests (ignorés) | Échecs | Pic mémoire des JVM de test |
|---|---|---|---|---|---|---|
| Référence (tel quel) | 1 | 51,7 s | 57 s | 2 252 (163) | 0 | — |
| Référence | 2 | 49,0 s | 53 s | 2 252 (163) | 0 | — |
| Référence (passes de contrôle, avec relevé mémoire) | 3 / 4 | 48,8 s / 49,3 s | 53 s / 55 s | 2 252 (163) | 0 | 4 467 Mo / 4 421 Mo |
| Option A (`NATIVE` sur les 6 classes recensées) | 1 | 50,1 s | 54 s | 2 252 (163) | 3 | 4 458 Mo |
| Option A | 2 | 48,4 s | 53 s | 2 252 (163) | 3 | 4 310 Mo |
| Option B (`NATIVE` pour toute la suite app) | 1 | 1 min 13,7 s | 79 s | 2 252 (163) | 15 | 3 131 Mo |
| Option B | 2 | 59,1 s | 64 s | 2 252 (163) | 15 | 3 204 Mo |

**Lecture.**
- **Option A** : aucun surcoût mesurable (dans le bruit, ± 2 s). Échecs = les 3 déjà analysés plus haut (A1 `SessionCarbsSoftCapAppTest`, B16 et C de `ResultScreenTest`), identiques sur les 2 passes.
- **Option B** : le surcoût (+10 à +25 s) vient presque entièrement des **6 tests qui échouent par délai dépassé** (`ComposeTimeoutException` après 10 s chacun : 3 dans `FuelingResetQaTest` = 31 à 36 s pour la classe contre 0,9 s, 1 dans `FuelingScreenTest`, 1 dans `AccessibilityAuditTest` = 11 à 15 s contre 1,4 s) et de l'ordre des classes dans les 4 JVM (queue d'exécution). Hors ces classes, la somme des durées par classe est inchangée (168 s en référence, 169 à 172 s en B, délais compris) : le rendu `NATIVE` lui-même ne coûte rien de visible, ce qui s'explique par le fait que les quelque 108 fichiers déjà annotés `NATIVE` font charger la bibliothèque graphique native dans chaque JVM de test dès aujourd'hui. Une fois les bancs réparés, la durée attendue en B est celle de la référence (≈ 49 s ici).
- **Mémoire et démarrage** : pas de hausse en B (pic plus bas, 3,1 à 3,2 Go contre 4,3 à 4,5 Go ; écart non expliqué, vraisemblablement lié au relevé toutes les 2 s et aux JVM en attente pendant les délais). Pas de différence de démarrage mesurable (même raison : `NATIVE` déjà chargé partout).
- **CI GitHub (runner Linux 4 cœurs ⇒ 2 JVM de test)** : la CI lance `./gradlew … test …`, donc la suite app deux fois (debug et release). Avec ≈ 170 s de temps cumulé par variante réparti sur 2 JVM, l'option A ou l'option B réparée ne changent rien d'appréciable ; l'option B **non réparée** ajouterait environ 6 × 10 s / 2 JVM ≈ +30 s par variante (≈ +1 min au total) et rendrait la CI rouge. Le rendu natif Linux x86-64 est déjà utilisé par la CI (fichiers annotés `NATIVE`) : pas de nouveau risque de plateforme.

### Option B : les 15 tests rouges (identiques sur les 2 passes)

Écran par défaut de Robolectric quand la classe ne fixe pas `qualifiers` : **320 × 470 dp**, mdpi.

| # | Classe | Test | Cause | Nature |
|---|---|---|---|---|
| 1 | `fueling/SessionCarbsSoftCapAppTest` | `texts are not cut at 200 percent on 360 dp` | Déjà connu (A1) : 5 blocs longs dans une `Column` sans défilement sur 780 dp | Défaut du banc |
| 2 | `session/ResultScreenTest` | `BUG-117 at 200 percent the health warning stays before the totem` | Déjà connu (B16) : `getBoundsInRoot()` vide pour le totem sous le pli | Défaut du banc |
| 3 | `session/ResultScreenTest` | `CA6 save, then saved without compose is disabled, link opens the detail` | Déjà connu (C) : clic sur « Plus de détail » hors écran, sans `performScrollTo()` | Défaut du banc |
| 4–9 | `fueling/FuelingScreenTest` | `gauges, adding a product and saving the plan` ; `without own products the composition offers…` ; `a model left in a saved plan is flagged` ; `two products with the same name are told apart…` ; `saving a plan above a limit asks for confirmation… (I2)` ; `propose turns into reset…` | Écran par défaut 320 × 470 dp : avec de vraies largeurs de texte, les 3 jauges passent sur 2 rangées et l'en-tête fixe (barre, « Où en est le plan », jauges) occupe 0–468 dp ; la zone défilante du plan a **0 dp de haut**, `performScrollTo()` ne peut rien rendre visible et les clics tombent hors écran (d'où « is not displayed » ou délai dépassé). Vert avec `qualifiers = "w360dp-h780dp"` (essai non commité) | Défaut du banc (écran irréaliste) ; mais révèle **BUG-200** (même écran inutilisable en paysage, voir ce ticket) |
| 10–12 | `fueling/FuelingResetQaTest` | `saved plan, reset, leave…` ; `saved plan, reset, save…` ; `rotation keeps the reset button and its touch target` | Même cause que 4–9 (classe sans `qualifiers`, 320 × 470 dp) : « Réinitialiser » inatteignable, l'attente du plan vide expire. Vert avec `w360dp-h780dp` (essai non commité) | Défaut du banc |
| 13 | `history/HistoryQaScreensTest` | `dark mode list and not started record - every target is at least 48 dp` | La puce « Période : Tout » est la dernière d'un groupe **à défilement horizontal** (`ChoiceGroupLayout.Scroll`) ; avec de vraies largeurs elle sort des 360 dp et sa zone de toucher **rognée** (`touchBoundsInRoot`) vaut 0 dp. La puce elle-même fait bien 48 dp | Défaut du banc (mesurer hors rognage ou faire défiler la rangée) |
| 14 | `session/NewSessionFlowTest` | `cycling with FTP 210 W, 1 h 25 at IF 0,70 gives 35 g per hour and is saved as planned` | Après « Plus de détail », « Glucides : étapes » est sous le pli (320 × 470 dp) ; `assertIsDisplayed()` sans `performScrollTo()`. Vert avec `performScrollTo()` (essai non commité) | Défaut du banc |
| 15 | `ui/AccessibilityAuditTest` | `first launch screens pass the minimal accessibility audit in both themes` | Sur 411 × 891 dp, le vrai texte de l'avertissement santé pousse la case « J'ai lu ces informations et je les accepte » sous le pli ; le clic sans `performScrollTo()` tombe hors écran, « Accepter et continuer » reste inactif, l'attente du profil expire. Vert avec `performScrollTo()` (essai non commité) | Défaut du banc |

**Bilan B** : 15 rouges, **aucun défaut de l'appli dû au rendu** ; 12 nouveaux par rapport au recensement (bancs écrits pour un texte sans largeur : écran par défaut trop petit, clic ou assertion sans défilement, bornes rognées). En chemin, un défaut réel **indépendant du mode graphique** a été trouvé : BUG-200 (« Composer le ravito » en paysage). Réparer B = point 2 de la proposition plus 4 classes (`FuelingScreenTest`, `FuelingResetQaTest` : `qualifiers` réalistes ; `NewSessionFlowTest`, `AccessibilityAuditTest` : `performScrollTo()` ; `HistoryQaScreensTest` : bornes non rognées ou défilement de la rangée) ; taille **S** de plus.

**Recommandation QA (à trancher par l'architecte)** : option B, qui ne coûte rien en durée ni en mémoire une fois les 12 bancs réparés et supprime la classe de tests vides de sens au lieu de la surveiller par un garde-fou ; à défaut, option A plus le garde-fou du point 5.

L'état de l'option B (une ligne dans `robolectric.properties`, tests rouges compris) est commité sur `study/198-rendu-natif` pour référence ; il n'est pas destiné à être fusionné.

## Avis de l'architecte (07/12/2026)

### 1. Option retenue : **B** (rendu `NATIVE` pour toute la suite de l'app)
- **Pourquoi.** Les mesures montrent qu'une fois les bancs réparés B ne coûte rien (durée ≈ référence, mémoire non supérieure, bibliothèque native déjà chargée dans chaque JVM par les ~108 fichiers annotés, déjà utilisée par la CI Linux). B **supprime la cause** (un mode où le texte n'a pas de largeur) au lieu de la surveiller : plus besoin de se souvenir d'annoter, plus de piège « 200 % vide de sens » pour les tickets suivants, et la règle de `tests.md` § 1.2 devient une règle de configuration, pas une discipline. A laisse vivre deux modes de rendu dans la suite et repose sur un garde-fou heuristique (police agrandie, `lineCount`…) qui aurait ses propres trous (« 200 kg », « whole window »).
- **Ce que B a révélé est utile** : 12 bancs écrits pour un texte sans largeur (clic sous le pli sans `performScrollTo`, bornes rognées, écran par défaut irréaliste) et un vrai défaut de l'appli (BUG-200). C'est précisément ce que l'on veut que la suite voie.
- **Mécanisme** : une ligne `graphicsMode=NATIVE` dans `app/src/test/resources/robolectric.properties` (lu par Robolectric 4.18.1, vérifié par la QA), avec un commentaire qui renvoie à BUG-198. Pas de `systemProperty` dans `app/build.gradle.kts` (un seul endroit, visible à côté de `application=`). Le module `:data` n'est pas concerné (pas de tests de disposition).
- **Annotations existantes** `@GraphicsMode(NATIVE)` (~110) : **les garder** dans ce ticket. Elles deviennent redondantes mais sont inoffensives ; les retirer en masse créerait un gros diff et des conflits avec les tickets en cours, pour aucun gain. Retrait éventuel plus tard, au fil des modifications des fichiers (pas de ticket dédié).

### 2. Taille d'écran par défaut : **oui, `qualifiers=w360dp-h780dp`** dans `robolectric.properties`
- **Pourquoi.** L'écran par défaut de Robolectric (320 × 470 dp, mdpi) ne correspond à aucun téléphone visé ; tous les tickets écrivent « sur 360 dp » et 172 fichiers fixent déjà leur propre `qualifiers` (la plupart `w360dp-h780dp` ou proche). Le défaut de la suite doit être le téléphone de référence, et les petits écrans / le paysage doivent être des **cas voulus et nommés** (test explicite), pas un hasard de configuration. C'est d'ailleurs ainsi que BUG-200 sera couvert (test `w780dp-h360dp-land` dédié).
- **Portée.** Une valeur de classe ou de méthode `@Config(qualifiers = "…")` remplace celle du fichier : les 172 fichiers qui fixent déjà leur écran ne changent pas. Seules les classes sans `qualifiers` passent de 320 × 470 à 360 × 780 dp. Une valeur commençant par `+` (cumul) dans une classe s'ajoutera au défaut : à vérifier par une recherche (`qualifiers = "+`) avant de conclure.
- **Conséquences attendues.** Les 9 rouges `FuelingScreenTest` / `FuelingResetQaTest` repassent au vert **sans toucher aux tests** (même essai que la QA avec `w360dp-h780dp`) ; d'autres classes sans `qualifiers` peuvent changer de résultat dans les deux sens : à mesurer par un passage complet (voir CA). La largeur 320 dp n'est plus testée par défaut : si un ticket exige « petit écran 320 dp », il le fixe explicitement (aucun test actuel ne semble s'appuyer sur le défaut pour cela — à confirmer pendant le passage complet). Le piège noté en `tests.md` (dialogue à champ jamais « au repos » en `w360dp-h800dp`) a été relevé en rendu `LEGACY` ; il est à revérifier en `NATIVE`, et toute classe concernée fixe alors son écran elle-même.
- **Ne pas** corriger les clics « sous le pli » par cette seule taille : `NewSessionFlowTest` et `AccessibilityAuditTest` (411 × 891 dp, explicite) restent à réparer par `performScrollTo()`. Règle : un clic ou un `assertIsDisplayed()` sur un élément d'un contenu défilant est toujours précédé de `performScrollTo()`, quelle que soit la taille de l'écran.

### 3. Garde-fous pour que les futurs tests « 200 % » ne redeviennent pas vides
1. **Témoin à l'exécution (obligatoire, petit)** : un test `RenderingDefaultsTest` **sans aucune annotation ni `@Config` d'écran** qui (a) mesure un `Text` d'une phrase courte à 100 % et vérifie une largeur réaliste (ex. > 60 dp ; en `LEGACY` elle vaut quelques pixels), (b) vérifie que la fenêtre fait 360 × 780 dp. Il échoue si quelqu'un retire ou casse la configuration de `robolectric.properties`. C'est plus sûr qu'une lecture du fichier : il prouve l'effet, pas le texte.
2. **Garde-fou de source (obligatoire, très petit)** : interdire `GraphicsMode.Mode.LEGACY` dans `app/src/test` (0 occurrence aujourd'hui), sur le modèle de `TestClockGuardTest` / `RealAppRuleGuardTest` (code sans commentaires ni chaînes), avec un exemple fautif et un exemple valide. Si un jour un test a besoin de `LEGACY`, on ouvre une exception nommée dans le garde-fou, justifiée dans le ticket.
3. **Règles dans `docs/tests.md` § 1.2** (remplacer la règle actuelle « Mesures de texte en rendu `NATIVE` », rédaction par la QA) :
   - la suite tourne en `NATIVE` sur 360 × 780 dp par défaut (`robolectric.properties`) ; ne pas annoter `LEGACY` ; tout autre écran (petit, paysage, tablette) est fixé explicitement par `@Config(qualifiers = …)` ;
   - **défilement** : `performScrollTo()` avant tout clic ou `assertIsDisplayed()` dans un contenu défilant ;
   - **positions** : pour « dans l'écran », « au-dessus de », « aligné à droite », utiliser des bornes **non rognées** (`getUnclippedBoundsInRoot()` ou l'aide `layout()`), jamais `getBoundsInRoot()` / `touchBoundsInRoot` seuls (rognés à la racine, ils rendent la vérification vide) ;
   - **contre-épreuve** : tout test de disposition « texte entier / une ligne / empilé / dans l'écran » est accompagné, dans la fiche QA, d'une mutation qui le fait échouer (pratique du § 111).
   Pas de garde-fou statique sur `getBoundsInRoot()` : trop d'usages légitimes, il ferait du bruit ; la règle et la revue suffisent.

### 4. Découpage, taille, critères d'acceptation
**Un seul ticket de correction (BUG-198), taille M (environ une journée)**, en deux commits lisibles :
- *Commit 1 — configuration et bancs* : `graphicsMode=NATIVE` + `qualifiers=w360dp-h780dp` dans `robolectric.properties` ; réparation des bancs rouges restants (attendus : `SessionCarbsSoftCapAppTest`, `ResultScreenTest` BUG-117 et CA6, `HistoryQaScreensTest`, `NewSessionFlowTest`, `AccessibilityAuditTest`, plus ce que révèle le passage avec le nouvel écran par défaut) ; témoin `RenderingDefaultsTest` ; garde-fou « pas de `LEGACY` ».
- *Commit 2 — tests rendus significatifs* : points 2 à 4 de la proposition (CA5 de `ResultScreenTest` : alignement à droite et « dans l'écran » sur bornes non rognées ; `FuelingJScreenTest` CA5 : largeur de chaque jauge ≥ 300 dp ; `PlanProductsSettingTest` CA6 : vérifier le repli **par manque de place** `[1, 2, 5]` ; `HomeSessionsQaTest` et `LiveDueCardScreenTest` : rien à changer sinon la contre-épreuve).

Critères d'acceptation :
1. [x] `robolectric.properties` contient `graphicsMode=NATIVE` et `qualifiers=w360dp-h780dp`, commentés (renvoi à BUG-198) ; aucune annotation `GraphicsMode.Mode.LEGACY` dans `app/src/test`.
2. [x] `./gradlew :app:testDebugUnitTest` vert sur **2 passes complètes** consécutives ; durée de la tâche de test ≤ référence + 10 % sur le même poste (référence ≈ 49-52 s), relevée comme dans les « Mesures du 07/12 ». `./gradlew test` (debug et release) vert.
3. [x] La fiche liste toute classe dont le résultat a changé avec le nouvel écran par défaut (dans un sens ou dans l'autre) et la cause ; aucun test n'est « réparé » en élargissant l'écran ou en retirant une vérification : la correction porte sur le banc (défilement, bornes non rognées, écran fixé explicitement quand le test l'exige).
4. [x] Les 17 tests (+ 1 fragile) du recensement vérifient réellement ce que leur nom annonce : pour chacun des 6 fichiers, **contre-épreuve** consignée (mutation temporaire : `maxLines = 1` / texte rogné pour les tests « entier » et « une ligne », ordre inversé pour BUG-117, valeur alignée à gauche pour CA5, jauges côte à côte forcées pour `FuelingJScreenTest` CA5, plafond de pastilles modifié pour CA6) ⇒ échec constaté, puis mutation retirée.
5. [x] Témoin `RenderingDefaultsTest` : vert ; **contre-épreuve** : ligne `graphicsMode` retirée ⇒ rouge (largeur), ligne `qualifiers` retirée ⇒ rouge (taille), puis remises.
6. [x] Garde-fou « pas de `LEGACY` » : exemples fautif et valide dans le test ; contre-épreuve : annotation `LEGACY` ajoutée à une classe ⇒ rouge.
7. [x] `docs/tests.md` § 1.2 réécrit selon le point 3 ci-dessus (par la QA) — rédigé par le développeur avec la correction, à relire par la QA.
8. [x] Aucun fichier de `app/src/main` modifié (le défaut de l'appli est traité par BUG-200).

**Repli** si le passage complet avec `qualifiers` par défaut fait changer de résultat un grand nombre de classes sans rapport avec le recensement (au-delà d'une dizaine) : livrer `NATIVE` seul dans ce ticket (bancs fixés par `qualifiers` de classe pour `FuelingScreenTest` et `FuelingResetQaTest`), et ouvrir un ticket séparé pour l'écran par défaut. Décision du chef de projet sur le constat chiffré, sans repasser par l'architecte.

Pas d'ADR : changement de configuration des tests, consigné dans `tests.md` § 1.2 et dans cette fiche.

### 5. Ordre recommandé de BUG-198, BUG-199, BUG-200 et parallélisme
- **BUG-199 (XS)** et **BUG-198 (M)** peuvent partir **en parallèle** tout de suite : fichiers disjoints (199 : `RealAppRuleGuardTest.kt`, ADR 012 ; 198 : `robolectric.properties`, tests listés ci-dessus, nouveau témoin et nouveau garde-fou). Seul fichier commun possible : `docs/tests.md` (§ 1.2 pour 198, éventuellement § 110 pour 199) ⇒ conflit de texte trivial ; fusionner 199 en premier (le plus court), 198 se recale.
- **BUG-200** : d'abord la **vérification sur le S25** (quelques minutes, sans code) ; puis réalisation **après la fusion de 198**, pour écrire son test paysage directement dans la configuration finale (`NATIVE`, écran par défaut 360 × 780) et éviter un conflit dans `FuelingScreenTest` / `FuelingResetQaTest`, que 198 peut toucher. 200 est le seul des trois qui modifie l'appli (`FuelingScreens.kt`, `FuelingGaugeModel.kt`) ; il demande en plus la validation du designer UX et du porteur.
- Ordre : 199 ∥ 198 (et vérification S25 de 200 pendant ce temps) → 200.

### BUG-199 : où le garde-fou pourrait voir une `RealAppRule` sans `@get:Rule` (piste, non modifié)
Dans `app/src/test/kotlin/app/fuel/testing/RealAppRuleGuardTest.kt`, objet `RealAppRules` : la regex `rule = Regex("""\bRealAppRule\s*\(""")` (ligne 135), utilisée par `testViolations` (ligne 147), se contente de la présence du constructeur. La remplacer par une regex qui exige l'annotation juste avant la déclaration, appliquée au code déjà débarrassé des commentaires et chaînes (`BackgroundScopeRules.codeOnly`), par exemple :
`@get:Rule\s*\(\s*order\s*=\s*0\s*\)\s*(?:(?:private|internal|public)\s+)?val\s+\w+\s*(?::\s*RealAppRule\s*)?=\s*RealAppRule\s*\(`
et signaler en plus chaque `RealAppRule(` qui n'est pas précédé de cette annotation (message : « RealAppRule sans @get:Rule(order = 0) »). Ajouter à `faulty samples are caught` l'exemple de BUG-199 (`private val realApp = RealAppRule()` sans annotation) et, à `valid samples are accepted`, une variante avec type explicite. Complément possible à l'exécution : `RealAppRule.apply` positionne un drapeau, et la fabrique `screenViewModelFactory` (ou `StrictFuelApplication`) échoue sous Robolectric si l'appli réelle crée un ViewModel sans règle active — à arbitrer par l'architecte (ADR 012).

## Réalisation (07/12/2026, développeur)

Branche locale `fix/198-rendu-natif` (base e3c5b96), deux commits comme le découpage de l'avis. Aucun fichier de `app/src/main` modifié. Détail des cas, des contre-épreuves et des mesures : `docs/tests.md` § 112 ; règles : § 1.2 réécrit.

### Commit 1 — configuration et bancs
- `app/src/test/resources/robolectric.properties` : `graphicsMode=NATIVE`, `qualifiers=w360dp-h780dp`, commentés. Recherche des `qualifiers = "+…"` : aucune ; deux valeurs partielles sans `+` (`"xxhdpi"`, `"notnight"`) remplacent le défaut comme avant.
- **Classes dont le résultat a changé** (passage complet avec la seule configuration, 11 rouges) :
  | Classe | Test(s) | Cause | Correction du banc |
  |---|---|---|---|
  | `SessionCarbsSoftCapAppTest` | texts are not cut at 200 percent | 5 blocs longs dans une `Column` sans défilement (« déborde en hauteur ») | `verticalScroll` comme à l'écran ; la vérification des textes est inchangée |
  | `ResultScreenTest` | BUG-117 at 200 percent | bornes rognées vides pour le totem sous le pli | bornes non rognées (`layout()`), plus « non vides » |
  | `ResultScreenTest` | CA6 save… link opens the detail | clic hors écran | `performScrollTo()` avant « Plus de détail » |
  | `HistoryQaScreensTest` | dark mode list… 48 dp | puce « Période : Tout » au bout d'une rangée à défilement horizontal, zone de toucher rognée à 0 dp | chaque cible est amenée dans la zone visible (`performScrollTo`) puis mesurée ; seuil 48 dp inchangé |
  | `AccessibilityAuditTest` | first launch screens… | case « J'ai lu… » sous le pli, clic hors écran | `performScrollTo()` |
  | `ScheduleScreenJQaTest` (1), `ScheduleScreenJTest` (2), `ScheduleScreenTest` (1), `ProductStockScreenTest` (2) | tests qui ouvrent un dialogue à champ | piège connu (§ 59.1 / 66.1) : dialogue à champ jamais « au repos » sur 360 dp, délai de 60 s ; reproduit avec un `AlertDialog` Material 3 nu, sans code de l'appli ⇒ Robolectric | écran nommé `TestScreens.DIALOG_WITH_FIELD` (320 × 780 dp, l'ancienne largeur par défaut) sur ces 6 méthodes seulement |
  - Repassés au vert grâce à l'écran par défaut (rouges dans l'étude en `NATIVE` seul) : `FuelingScreenTest` (6), `FuelingResetQaTest` (3), `NewSessionFlowTest` ; ce dernier reçoit quand même `performScrollTo()` avant « Glucides : étapes » (règle de l'avis).
  - Aucune autre classe ne change ; 4 classes nouvelles en tout, sous le seuil de repli (une dizaine).
- Témoin `testing/RenderingDefaultsTest` (sans `@GraphicsMode` ni écran) : phrase « Composer le ravito » > 60 dp ; écran 360 × 780 dp et contenu Compose large de 360 dp.
- Garde-fou `testing/NoLegacyGraphicsGuardTest` : `Mode.LEGACY` (qualifié ou importé) et `@GraphicsMode(LEGACY)` interdits dans `app/src/test`, commentaires et chaînes ignorés, liste d'exceptions vide ; exemples fautifs (5) et valides.

### Commit 2 — tests rendus significatifs
- `ResultScreenTest` CA5 à 200 % : bornes non rognées ; pour « Durée » et « Indice d'intensité », valeur au bord droit du contenu de sa ligne (bord de la ligne − marge intérieure, ± 1 px), à droite de son libellé, valeur et libellé dans l'écran, bords droits égaux.
- `FuelingJScreenTest` CA5 : **écart à l'avis** — la jauge « en ligne » de cet écran ne remplit pas la largeur (≈ 234 dp à 200 %, `Row` sans `fillMaxWidth`), le seuil « ≥ 300 dp » ferait échouer un écran conforme. Le test vérifie que chaque jauge est plus large que haute (la jauge compacte est une colonne de 100 dp de large) et que les trois sont l'une sous l'autre (positions non rognées).
- `PlanProductsSettingTest` CA6 : chaque rangée cache plus de pastilles que le seul plafond de nombre (repli **faute de place** ; mesuré 1, 2, 5) ; pastilles dans leur rangée sur bornes non rognées.
- `HomeSessionsQaTest`, `LiveDueCardScreenTest` : inchangés (significatifs en `NATIVE`), contre-épreuve seulement.
- Contre-épreuves des 6 fichiers, du témoin et du garde-fou : `tests.md` § 112 (toutes rouges, puis mutation retirée). En plus : la mutation de `HomeSessionsQaTest` rejouée en `LEGACY` laisse les 10 tests verts, preuve qu'ils étaient vides avant.

### Mesures
- `./gradlew :app:testDebugUnitTest --rerun --profile`, 2 passes : 2 257 tests (163 ignorés), 0 échec ; tâche de test 53,2 s et 56,7 s (référence de l'étude 49–52 s : dans + 10 % de la référence haute, au-dessus de la basse ; conditions non isolées). À remesurer par la QA sur poste calme.
- `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : vert (data 190 dont 1 ignoré, engine 494, network 143).
- `INTERVALS_CLIENT_ID=fake-qa198 ./gradlew test` : vert. Dans ce projet, `test` ne lance que les variantes debug (aucune tâche `testReleaseUnitTest`, `--dry-run` vérifié) : la partie « release » du CA2 est sans objet.

### Défauts de l'appli
Aucun trouvé (hors BUG-200, non traité ici).

### Comment tester
1. `./gradlew :app:testDebugUnitTest --rerun` : vert.
2. Retirer `graphicsMode=NATIVE` de `robolectric.properties` ⇒ `RenderingDefaultsTest` rouge ; retirer `qualifiers=…` ⇒ rouge ; remettre.
3. Ajouter `@GraphicsMode(GraphicsMode.Mode.LEGACY)` sur une classe de test ⇒ `NoLegacyGraphicsGuardTest` rouge.
4. Rejouer une mutation du § 112 (ex. `fittingCount` qui ignore la largeur) ⇒ le test visé est rouge.

## Revue et QA (07/12/2026, branche `integration/vague7`)
Verdict : **validé**, avec un point à trancher (durée). Détail : `docs/tests.md` § 113.
- **CA1, CA8** : conformes (`robolectric.properties` commenté ; aucun `LEGACY` ; seul `app/src/test`, `robolectric.properties` et `docs/` changent).
- **CA3 — aucun test affaibli** : chaque test modifié comparé avant / après. `SessionCarbsSoftCapAppTest` : le `verticalScroll` reproduit la pile réelle de `SubScreen` (défilement puis marge `screenMargin`), assertion inchangée. `ResultScreenTest` BUG-117 et CA5, `PlanProductsSettingTest` CA6 : vérifications plus fortes (bornes non rognées, non vides, alignement réel, repli faute de place). CA6 de `ResultScreenTest`, `NewSessionFlowTest`, `AccessibilityAuditTest` : même vérification précédée de `performScrollTo()`. `HistoryQaScreensTest` : seuil et nœuds inchangés ; le défilement ne peut pas masquer une cible trop petite.
- **`FuelingJScreenTest` CA5, écart à l'avis** : accepté (la jauge en ligne fait ≈ 234 dp, « ≥ 300 dp » serait faux). Trou comblé par la QA : rien ne vérifiait que chaque jauge tient entière dans l'écran ⇒ assertion ajoutée, contre-épreuve faite (colonne décalée de 150 dp : seule la nouvelle assertion échoue).
- **`TestScreens.DIALOG_WITH_FIELD`** : explication vérifiée par une sonde `AlertDialog` Material 3 nu (champ : bloque à 360 et 411 dp, passe à 320 dp ; sans champ : passe à 360 dp). Piège Robolectric, pas de l'appli ; les 6 méthodes sont des tests de comportement, le contournement ne masque aucune vérification de disposition.
- **Contre-épreuves rejouées** (CA4 à CA6) : témoin `RenderingDefaultsTest` (les deux lignes, séparément), garde-fou `LEGACY` (forme importée), `HistoryQaScreensTest` (dédiée, absente de la réalisation : rouge « « Période : Tout » haut de 40.0.dp » quand la puce hors écran est réduite **et** que l'élargissement automatique de la zone de toucher à 48 dp est neutralisé — sans cette neutralisation la mutation reste verte, ce qui est consigné au § 1.2).
- **CA7** : § 1.2 relu et complété par la QA (`assertIsDisplayed` = partie visible ; zones de toucher élargies par Compose ; contre-épreuve consignée avec son message ; portée du piège du dialogue à champ).
- **CA2** : suite complète verte (app 2 257 dont 163 ignorés, data 190, engine 494, network 143 ; lint, spotless, assemblages debug et release). 3 passes `--rerun` sur poste calme : **54,2 / 54,5 / 55,6 s** contre 49-52 s de référence (moyenne 49,7 s) : + 10 % sur la moyenne, + 5 % sur la référence haute. Somme des durées par classe inchangée (170 s contre 168 s) : l'écart vient de la répartition entre JVM, pas du rendu. **À trancher** par le chef de projet : accepter, ou fixer la nouvelle référence à ≈ 55 s.
- Aucun défaut de l'appli trouvé (BUG-200 reste ouvert à part).
