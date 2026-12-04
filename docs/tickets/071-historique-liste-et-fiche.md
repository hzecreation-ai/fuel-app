# Ticket 071 — Historique J : liste et fiche d'une séance

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : M/L
- **Dépendances** : 058, 059, 060, 062 ; **réponse du PO à la question 5** des spécifications (tolérance « Comme prévu » et libellés « 50 g de moins ») : donnée le 01/12/2026, voir « Décisions du PO »
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.11, §3.12 ; planche 2 écrans 3 et 4 ; tickets 016, 034, 042, 045, 053 ; HIS-1, HIS-3
- **Parallélisme** : en même temps que 072 **à condition de respecter le partage** : ce ticket possède `HistoryScreens.kt`, `HistoryRoutes.kt`, `ReplanPanel.kt` et `FeelingViews.kt` ; 072 possède `FeedbackScreen.kt` et `FeedbackScales.kt`. Aussi en parallèle avec les autres écrans.

## Objectif
L'historique devient un onglet de J : titre et compteur, filtres en choix groupés défilants, une séance = une ligne haute avec mini-jauge et ressenti en mots ; la fiche montre « réalisé sur prévu » en trois jauges.

## Périmètre
- **Liste** : titre d'onglet + compteur (« 3 séances sur 30 jours ») ; filtres sport et période en deux `ChoiceGroup` défilants (coche sur le filtre actif) ; ligne segmentée : jour, nom, sport et durée, mini-jauge fleur « 140 / 190 g », ressenti en trois mots, `StatusPill` (« Pas démarrée » ambre à sablier, « Terminée ») ; états vide (« Pas encore de séance. Ta première sortie arrivera ici. ») et filtres sans résultat (« Rien sur cette période » + « Tout afficher »).
- **Fiche** : trois `ShapeGauge` « réalisé sur prévu » et phrase de bilan ; ressenti en trois tuiles connectées + symptômes + note, lien « Modifier » dans l'en-tête de section (description « Modifier le ressenti ») ; prises en liste segmentée avec pastille-bascule « Pris » / « Marquer pris » (cible 48) ; mention « dont ≈ 50 g estimés » ; « Supprimer la séance » en bouton `Danger` texte, avec confirmation.
- **Séance « Pas démarrée »** (053) : pas de jauges ; bloc d'explication + paire « Replanifier » + « Enregistrer comme faite » (≥ 56 dp) ; panneau de replanification (`ReplanPanel.kt`) avec `ChoiceGroup` (Aujourd'hui, Demain, Autre date) et `FuelTextField` pour l'heure.
- **Phrases d'état** (« Comme prévu », « 50 g de moins ») : fonction pure testée en JVM, tolérance donnée par le PO (réponse notée ici).
- Textes nouveaux dans `res/values/strings_history_j.xml`.

## Critères d'acceptation
- [ ] CA1 : une ligne entière est cliquable (≥ 56 dp) et ouvre la fiche ; le ressenti est lisible en mots.
- [ ] CA2 : le filtre actif est marqué par une coche en plus de la couleur ; filtres conservés à la mort du processus (inchangé).
- [ ] CA3 : la dernière ligne n'est pas cachée par la barre flottante.
- [ ] CA4 : fiche : prévu et réalisé lisibles pour les trois nutriments sans défiler (360 × 780, 100 %) ; l'estimé est distingué du confirmé par un texte.
- [ ] CA5 : « Supprimer » demande confirmation ; « Replanifier » et « Enregistrer comme faite » au pouce, ≥ 56 dp ; parcours du 053 inchangé (tests verts).
- [ ] CA6 : phrases d'état conformes à la réponse du PO (tests JVM aux bornes).
- [ ] CA7 : à 200 %, jauges en lignes, aucune valeur tronquée.

## Tests existants impactés
`HistoryScreensTest`, `HistoryQaScreensTest`, `HistoryQaTest`, `HistoryViewModelTest` (inchangé), `HistoryCaptureTest`, tests du 053 (`ReplanScreenTest`) : textes conservés. Les puces de filtre deviennent des options de `ChoiceGroup` : `assertIsSelected` reste valable (060, CA1).

## Décisions du PO (01/12/2026)
Réponse à la question 5 des spécifications J (déléguée par le porteur). Principe : l'historique **compare au plan**, il ne juge pas la consommation (prescrire, pas contrôler). On dit donc « Comme prévu » et « de moins / de plus », jamais « Dans la cible », « trop », « pas assez », « bien » ou « attention ». Le réalisé est déclaratif et la boisson estimée : les mots restent factuels.

**D1 — Référence et tolérance**
- Référence = le **prévu** de la séance (`NutrientRecord.planned`), pas la cible du moteur.
- Tolérance **identique aux jauges du ravito** (une seule notion de « proche » dans l'appli), lue dans les mêmes paramètres (`inRangeTolerance`, `sodiumLowerTolerance`), jamais recopiée en dur :
  - glucides et eau : ± 10 % du prévu ;
  - sodium : − 20 % / + 10 % du prévu (BUG-042, décision du porteur du 30/11).
- Bornes **incluses** : « Comme prévu » si `prévu × (1 − basse) ≤ réalisé ≤ prévu × (1 + haute)`.
- Comparaison faite sur les **valeurs affichées** (arrondies) pour que le chiffre et le mot ne se contredisent jamais (même esprit que `gaugeDecimals`) : glucides au gramme, eau à 10 mL près, sodium à 10 mg près. L'écart affiché = réalisé arrondi − prévu arrondi.
- Choix du projet [INCERTAIN] pour le pas d'arrondi (10 mL, 10 mg) ; la tolérance elle-même est déjà validée côté ravito.

**D2 — Libellés exacts** (sous la jauge, 2 lignes max à 100 dp ; la description d'accessibilité dit la phrase longue)
| Situation | État de la jauge | Texte affiché | Description |
|---|---|---|---|
| Dans la tolérance | `InTarget` (vert, coche) | « Comme prévu » | « Comme prévu » |
| En dessous | `Below` (jaune, flèche bas) | « 50 g de moins » · « 400 mL de moins » · « 150 mg de moins » | « 50 g de moins que prévu » |
| Au-dessus | `Above` (corail, flèche haut) | « 50 g de plus » · « 400 mL de plus » · « 150 mg de plus » | « 50 g de plus que prévu » |
| Prévu nul, réalisé > 0 | `Above` | « 20 g hors plan » | « 20 g pris hors plan » |
| Prévu nul, réalisé nul | `Empty` | « Non prévu » | « Non prévu » |
| Eau ou sodium « à la soif » (`byThirst`) | `Empty`, sans chiffre de prévu | « À la soif » | « Bu à la soif, sans plan » |

Nombres : espace insécable avant l'unité, espace fine insécable pour les milliers (« 1 200 mL de moins »). Valeur estimée : « dont ≈ 400 mL estimés » sous la jauge (§3.12), arrondi identique.

**D3 — Phrase de bilan** (sous les trois jauges, `bodyMedium`, nutriments « à la soif » ou « Non prévu » ignorés)
- Tous « Comme prévu » : « Ravito pris comme prévu. »
- Sinon : « Écart au plan : glucides. » / « Écart au plan : glucides et eau. » / « Écart au plan : glucides, eau et sodium. » (ordre fixe glucides, eau, sodium).
- Séance terminée plus courte que prévu (durée réelle < 90 % de la durée prévue, `kind == DONE`) : phrase ajoutée « Séance plus courte que prévu (2 h 05 au lieu de 2 h 30). » — elle explique un « de moins » sans le juger. Séance interrompue (`ABANDONED`) : « Fin de séance inconnue : le réalisé est une estimation. »
- Aucun plan (`hasPlan == false`) : pas de jauges ni de bilan, phrase « Pas de plan de ravito pour cette séance. »

**D4 — Liste** : la mini-jauge fleur « 140 / 190 g » prend l'état glucides de D1 (couleur + icône) ; pas de phrase sur la ligne (place), la description dit « Glucides : 140 g sur 190 g prévus, 50 g de moins ». Séance « Pas démarrée » : pas de mini-jauge.

**Cohérence vérifiée** : ravito = plan comparé à la **cible** (± 10 %, sodium − 20 / + 10 %, libellés « Dans la cible ») ; historique = réalisé comparé au **plan**, mêmes bornes, mots différents (« Comme prévu ») parce que la référence n'est pas la même. La séance en cours garde sa propre règle (écart d'une prise, `LiveSessionModel`), adaptée au suivi en direct : non modifiée.

**Critères de recette ajoutés** (complètent CA6, tests JVM aux bornes) :
- [ ] R1 : glucides prévus 190 g : 171 g → « Comme prévu » ; 170 g → « 20 g de moins » ; 209 g → « Comme prévu » ; 210 g → « 20 g de plus ».
- [ ] R2 : sodium prévu 1 000 mg : 800 mg → « Comme prévu » ; 790 mg → « 210 mg de moins » ; 1 100 mg → « Comme prévu » ; 1 110 mg → « 110 mg de plus ».
- [ ] R3 : eau prévue 1 500 mL, réalisé 1 348 mL (affiché 1 350) → « Comme prévu » ; 1 344 mL (affiché 1 340) → « 160 mL de moins ».
- [ ] R4 : `byThirst` → « À la soif », aucune flèche ; prévu 0 et réalisé 0 → « Non prévu ».
- [ ] R5 : aucun libellé de l'historique ne contient « cible », « trop », « pas assez » ni « bien » (test sur les ressources `strings_history_j.xml`).
- [ ] R6 : bilan « Séance plus courte que prévu » présent à 89 % de la durée prévue, absent à 90 %.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : liste, liste vide, filtres sans résultat, fiche terminée, fiche « Pas démarrée », replanification → `docs/captures/071-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (02/12/2026)

### Fait
- **Phrases d'état** : nouveau modèle pur `feature/history/RecordComparisonModel.kt` (testé en JVM, `RecordComparisonModelTest`, R1 à R4 et R6 aux bornes). Tolérance lue dans les paramètres du moteur enregistrés avec la séance (`paramsJson` → `inRangeTolerance`, `sodiumLowerTolerance`, défauts si illisibles), comparaison sur les valeurs affichées (glucides au gramme, eau et sodium à 10 près, demi vers le haut), écart = réalisé arrondi − prévu arrondi. Bilan D3 (ordre fixe, plus courte sous 90 %, fin inconnue si interrompue, phrase « Pas de plan »).
- **Liste** (`HistoryScreens.kt`) : titre + compteur (`plurals`), filtres en deux `ChoiceGroup` défilants (coche), lignes connectées entièrement cliquables (jour, nom, sport et durée, mini-jauge fleur colorée selon D4 avec icône d'état, ressenti en trois mots, `StatusPill` « Terminée » / « Pas démarrée » / « Interrompue » / « En cours », chevron), `EmptyState` vide et « Rien sur cette période » + « Tout afficher » (nouvelle action `HistoryActions.onShowAll`, reliée dans `HistoryRoutes.kt` aux deux sélecteurs existants du ViewModel, sans le modifier), `LoadingBlock` au chargement, marge de fin sous la barre flottante conservée.
- **Fiche** : en-tête + pastille d'état ; « Réalisé sur prévu » en trois `ShapeGauge` (en lignes dès 115 % de police) avec « dont ≈ … estimés » ; bilan ; ressenti en trois tuiles connectées (`FeelingViews.kt`, empilées au-delà de 130 %) + symptômes et note, lien « Modifier » dans l'en-tête (lu « Modifier le ressenti »), tuile tonale « Ajoute ton ressenti » sinon ; prises en liste segmentée avec pastille-bascule « Pris » (verte) / « Marquer pris » (tonale), cible 48, pied « Tout marquer « Pris » » ; « Supprimer la séance » en `FuelButton` `Danger`, confirmation inchangée.
- **Pas démarrée** : pas de jauges, `InfoBlock` + `ActionPair` « Replanifier » / « Enregistrer comme faite » (68 dp). **Replanification** (`ReplanPanel.kt`) : `ChoiceGroup` (Aujourd'hui, Demain, Autre date → calendrier), `FuelTextField` pour l'heure, `ActionPair` Annuler / Valider.
- **Kit (petites modifications rétrocompatibles)** : `ChoiceOption.description` (description d'accessibilité facultative, garde « Sport : Tous » et « Autre date : sam. 5 déc. Changer la date ») ; `ActionPair.primaryDescription` / `secondaryDescription` (garde « Replanifier la séance : … ») ; `ShapeGauge.targetValue` nullable (eau « à la soif » sans chiffre de prévu) ; `SegmentedBlock` public (surface libre d'un groupe connecté, mince enveloppe de `SegmentSurface`).
- Textes nouveaux dans `res/values/strings_history_j.xml` (test R5 sur ce fichier).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.history.*"` (dont `RecordComparisonModelTest`, `HistoryJScreensTest` : CA1, CA2, CA4 à 360 × 780, CA5, CA7 à 200 %, R1, R5, R6).
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures FUEL_CAPTURES_PREFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.history.HistoryJCaptureTest"` → `docs/captures/071-{avant,apres}-*.png` (liste, liste vide, filtres sans résultat, fiche, fiche plus courte, fiche pas démarrée, replanification ; clair, sombre ; 100 et 200 %).
- Sur téléphone : onglet Historique, filtres, ouvrir une séance terminée, une séance « Pas démarrée » (Replanifier, Enregistrer comme faite), corriger une prise, supprimer.

### Libellés et tests modifiés
- « Modifier le ressenti » n'est plus un texte visible mais la description du lien « Modifier » : `HistoryScreensTest` et `HistoryQaScreensTest` le cherchent par description.
- « Noter le ressenti » (`record_feedback_add`) → « Ajoute ton ressenti » (`history_j_feedback_add`).
- « Aucune séance pour ces filtres. » (`history_empty_filtered`) → « Rien sur cette période » (`history_j_empty_filtered`) ; vide : « Pas encore de séance. Ta première sortie arrivera ici. » (`history_j_empty`).
- Ligne « Prévu / Réalisé » (`record_row_description`, `record_estimated`, `record_by_thirst`) → description de jauge (`history_j_gauge_description…`, phrase d'état longue, `history_j_estimated` « dont ≈ … estimés ») : deux tests de `HistoryScreensTest` mis à jour, aucun retiré.
- Tests transverses mis à jour pour ces libellés : `AccessibilityAuditTest`, `HomeRecordNavQaTest`, `NavigationShellTest` (« Ajoute ton ressenti »), `FuelAppTest`, `ProductDuplicateNavigationTest` (liste vide), `NavigationShellQaTest` (les légendes « Sport » / « Période » ne sont plus écrites : attente sur l'option « Tout » ; attente explicite du filtre sélectionné, revenu du ViewModel de façon asynchrone, qui échouait par moments sous charge).
- Les anciennes chaînes devenues inutiles restent dans `strings_history.xml` (fichier partagé avec le 072, pour éviter un conflit) : à nettoyer à la clôture du 024.

### Hypothèses
- Séance **en cours** : pas de jauges (le réalisé est partiel ; elle se suit sur son écran), comme pour « Pas démarrée ».
- Séance **interrompue** : jauges affichées (elle est corrigeable) avec la phrase « Fin de séance inconnue… » et l'encart existant « Séance interrompue… ».
- Milliers des phrases d'état et de « dont ≈ » en espace insécable normale (comme les chiffres du kit, BUG-101) plutôt qu'en espace fine.
- Pastille « Terminée » montrée sur chaque ligne terminée (ticket), bien que la planche ne la dessine pas.
- Durées affichées (« 2 h 30 ») avec espaces insécables pour ne jamais être coupées à 200 %.
- Si la police agrandie fait passer **une seule** jauge en ligne (cible à 5 chiffres), elle reste dans la rangée des trois : cas rare non traité.

## Revue + QA (02/12/2026)

**Verdict : à corriger avant fusion** (deux défauts de lisibilité à 200 %, petits correctifs dans `HistoryScreens.kt`). Le reste est conforme : modèle des phrases d'état juste, écrans conformes au kit et aux décisions du PO. Détail des cas : `docs/tests.md` §60.

### Revue
- **`RecordComparisonModel`** conforme à D1-D3 : référence = prévu ; tolérance lue dans `paramsJson` (`inRangeTolerance`, `sodiumLowerTolerance`, défauts si illisible), même règle que les jauges du ravito (sodium haut = `inRangeTolerance`, comme `FuelingScreens`) ; bornes incluses ; comparaison et écart sur les valeurs arrondies (1 g, 10 mL, 10 mg, demi vers le haut) ; libellés exacts de D2 (« Comme prévu », « 50 g de moins/plus », « hors plan », « Non prévu », « À la soif » sans chiffre de prévu ni flèche) ; bilan dans l'ordre fixe, « plus courte » sous 90 % pour `DONE` seulement, « fin inconnue » pour `ABANDONED`, « Pas de plan » sans plan. Aucun « trop », « pas assez », « bien », « cible » dans les textes de la fiche (y compris les anciennes chaînes réutilisées).
- **« Pas démarrée »** : « Enregistrer comme faite » + « Replanifier » (paire, ≥ 56 dp, description « Replanifier la séance : … »), suppression gardée ; panneau de replanification complet (Aujourd'hui / Demain / Autre date → calendrier, jours passés grisés, rouvrable même déjà choisi ; heure en `FuelTextField` avec erreur ; Annuler / Valider ; boîte de remise à zéro des horaires). Tests 053 verts.
- Aucun ViewModel, moteur ni modèle de données modifié ; `onShowAll` relié aux deux sélecteurs existants. Aucune valeur visuelle en dur (garde-fou 061 vert).
- **Attente de `NavigationShellQaTest`** : correcte et suffisante (voir §60, Q-071-14).
- **Anciennes chaînes** dans `strings_history.xml` : d'accord pour les laisser (072 en parallèle), à nettoyer au 080.
- Hypothèses du développeur acceptées (séance en cours sans jauges, interrompue avec jauges + phrase, espace insécable normale pour les milliers, pastille « Terminée » sur chaque ligne, durées insécables). Cas « une seule jauge en ligne » : non traité, rare, accepté.

### Kit : version à garder à la fusion avec 063 et 065
Les trois branches ajoutent les mêmes choses à `ui/components` ; conflits textuels certains sur `SegmentedGroup.kt` et `ActionPair.kt`.
- **`ActionPair`** : 063 et 071 ajoutent `primaryDescription` / `secondaryDescription` avec le **même** `Modifier.described` ; seule la place des paramètres diffère (071 avant `size`, 063 après `placement`). Garder **la version du 063** (paramètres en fin de liste) : tous les appels du 071 sont nommés, rien à changer.
- **`SegmentedBlock`** : garder **la version du 063** (`position`, `modifier`, `hero`, `tone: SegmentTone`, `content`) **en y ajoutant le paramètre `onClick: (() -> Unit)? = null` du 071**, passé à `SegmentSurface(onClick = onClick)`. Elle couvre l'usage du 065 (`SegmentedBlock(position, Modifier…)` et `hero = true`) ; supprimer la copie du 065 et celle du 071.
- `ChoiceOption.description` et `ShapeGauge.targetValue: String?` : propres au 071, sans conflit, rétrocompatibles.

### QA
- Tests ajoutés : `app/src/test/kotlin/app/fuel/feature/history/HistoryJQaTest.kt` (200 % natif sur liste, fiches ultra / à la soif / interrompue / pas démarrée, replanification, filtres sans résultat ; CA4 aux bornes ; CA3 sous la barre flottante ; contrastes ; cas limites du modèle). 2 tests ignorés avec la référence de leur bug.
- **BUG-123** (mineure) : liste à 200 %, pastille « Interrompue » coupée « Interrompu|e » ; mini-jauge « Non prévu » avec une flèche « en dessous » presque invisible (contraste ≈ 1,3:1) au lieu de la piste seule.
- **BUG-124** (moyenne, régression du 071) : fiche à 200 %, noms de prise coupés au milieu d'un mot (« Barre amand|e ») quand la pastille « Marquer pris » est à droite ; seuil de 96 dp de `SegmentedItem` insuffisant à 200 %.
- Captures du développeur relues : lisibles, contrastes corrects, cohérentes avec le rendu J ; la capture « fiche 200 % » s'arrête avant les prises, d'où BUG-124 non vu.
- Suite complète verte : appli 1 304 tests (77 ignorés : captures sans `FUEL_CAPTURES_DIR` et les 2 de BUG-123/124), données 158 (1 ignoré), moteur 439 ; 0 échec ; `spotlessCheck`, `assembleDebug` OK. Lint : 18 `UnusedResources`, toutes les anciennes chaînes de `strings_history.xml` laissées exprès (à nettoyer au 080), plus 5 avertissements préexistants.
- À vérifier sur le S25 : voir `docs/tests.md` §60.1.
