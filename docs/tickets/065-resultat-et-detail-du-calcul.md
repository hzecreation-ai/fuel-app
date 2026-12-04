# Ticket 065 — Résultat et détail du calcul (J)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (developpeur, 02/12/2026), branche `feature/065-resultat-et-detail-du-calcul`
- **Taille** : M
- **Dépendances** : 058, 059
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.5, §3.6 ; planche 1 écran 2 ; tickets 010, 019, 022, 023 ; CAL-1 à CAL-3, HYD-1
- **Parallélisme** : en même temps que 063, 066, 067, 069, 070… **075 (nouvelle séance) attend ce ticket** : le résultat et le formulaire sont aujourd'hui dans le même fichier.

## Objectif
Le résultat se lit d'un coup d'œil : un « totem » de trois segments, chaque besoin par heure dans sa forme (fleur citron pour les glucides), le total à droite, le conseil dessous, et la paire « Modifier » + « Enregistrer la séance » en bas.

## Périmètre
- **Premier commit, sans changement de comportement** : déplacer `ResultContent`, `DetailContent`, `ValueCard`, `MessageCard`, `StepList` de `feature/session/NewSessionScreens.kt` vers un nouveau `feature/session/ResultScreens.kt` (pur déplacement, relu à part). Ensuite, ce ticket ne touche plus `NewSessionScreens.kt`.
- `ResultScreens.kt`, `IntervalsResult.kt` (bandeaux de source, actions du résultat Intervals.icu, « Calcul en cours ») : adoption de `SegmentedGroup` (totem), `NutrientBadge` (fleur `Hero`, arche et gemme `Tonal`), `InfoBlock` (`Warning` pour chaleur ou plafond, au-dessus du conseil), `ActionPair` flottante (`FloatingBottomAction`).
- Séance déjà enregistrée : paire « Modifier » + « Composer le ravito ».
- Détail du calcul et « Après l'effort et hypothèses » : listes segmentées « libellé — valeur » (valeur `figureXSmall`, alignée à droite), une section par nutriment marquée par son badge 36, hypothèses en `InfoBlock`, pas d'action en bas.
- Textes nouveaux dans `res/values/strings_result_j.xml`.

## Critères d'acceptation
- [ ] CA1 : sur 360 × 780 dp à 100 %, les trois valeurs par heure et les trois totaux sont visibles sans défiler (test Compose sur cette taille).
- [ ] CA2 : unité plus petite que le chiffre ; la fleur est le seul aplat citron hors bouton.
- [ ] CA3 : avertissements (chaleur, plafond, sécurité) au-dessus du conseil, avec icône et texte ; textes de santé inchangés.
- [ ] CA4 : à 200 %, les formes passent à 36 dp et les valeurs s'écrivent en lignes ; aucune valeur tronquée.
- [ ] CA5 : détail du calcul : valeurs alignées à droite en chiffres tabulaires ; un libellé long passe à la ligne sans pousser la valeur hors de l'écran.
- [ ] CA6 : parcours inchangés : enregistrer, modifier, composer le ravito, résultat Intervals.icu direct (tests existants verts).

## Tests existants impactés
`NewSessionFlowTest`, `SessionQaTest`, `IntervalsDirectResultTest`, `IntervalsQaTest`, `Calculating*Test`, `SessionEditScreenTest` : textes conservés ; seuls les libellés renommés par J (listés ici) sont mis à jour.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : résultat manuel, résultat avec avertissement de chaleur, résultat Intervals.icu, détail du calcul → `docs/captures/065-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (developpeur, 02/12/2026)

### Fait
- **Commit 1, déplacement pur** (`3edaa59`) : `ResultContent`, `DetailContent`, `ValueCard`, `MessageCard`, `StepList` (et `lowerLabelRes`) passent de `NewSessionScreens.kt` à `ResultScreens.kt`, sans changement de comportement. `MessageCard` (encore utilisé par le formulaire) et `BottomAction` (utilisé alors par le résultat) passent de `private` à `internal`. `NewSessionScreens.kt` n'est plus touché ensuite (le 075 en est propriétaire).
- **Résultat** (`ResultScreens.kt`) : titre `headlineSmall` (nom de la séance Intervals.icu, sinon le sport) et sous-titre (« Vélo · 2 h 30 », ou la durée seule pour une saisie manuelle) ; « totem » `SegmentedGroup` de trois `SegmentedBlock` héros, chacun lu d'un bloc : `NutrientBadge` 92 dp (fleur `Hero`, arche et gemme `Tonal`) avec le besoin par heure et le mot du nutriment, total à droite en `figureLarge` avec unité plus petite (graisse 600, `onSurfaceVariant`, réduction automatique jusqu'à `figureDay`, jamais coupé) et « au total » ; avertissements du moteur en `InfoBlock` (`Warning`, ou `Safety` pour les risques de santé) sous le totem et **au-dessus** du conseil ; « Horaires des prises à recalculer » (023) en `InfoBlock` `Warning` ; conseil « À savoir » (`InfoBlock` `Info` : conditions retenues HYD-1 + « ce sont des estimations ») avec la ligne-lien « Après l'effort et hypothèses » vers le détail ; paire flottante `ActionPair` « Modifier » + « Enregistrer la séance » / « Mettre à jour la séance » / « Séance enregistrée » (désactivé), ou « Modifier » + « Composer le ravito » (`Ravito`) une fois enregistrée. Saisie manuelle enregistrée avec ravito : pastille `StatusPill` « Séance enregistrée ».
- **À 200 %** : le badge passe en ligne (forme 36 dp, « Glucides — 50 g/h »), le total en dessous (« 125 g au total ») ; la paire s'empile (kit).
- **Détail du calcul** (lecture seule, sans action en bas) : « Après l'effort » et « Hypothèses retenues » en `InfoBlock` ; une section par nutriment (glucides, eau, sodium) marquée par son badge 36 dp ; étapes en liste segmentée `SegmentedItem` « libellé — valeur », valeur en `figureXSmall` (chiffres tabulaires) alignée à droite, qui passe sous le libellé s'il ne lui reste pas 96 dp ; méthode et version du moteur dessous.
- **`IntervalsResult.kt`** : bandeaux de source et de météo en bloc connecté (logo Intervals.icu, icône d'info du kit au lieu du caractère « ⓘ ») ; `IntervalsResultActions` remplacé par `ResultActions` (paire du kit) ; « Calcul en cours » : phrase annoncée + `LoadingBlock` (blocs fantômes) au lieu de la barre linéaire. `IntervalsIncompleteNotice` (affiché dans le formulaire) inchangé.
- **Logique pure** `ResultScreenModel` (testée en JVM) : variante d'un avertissement, répartition des étapes « eau et sodium » en deux sections, action principale, bouton d'enregistrement actif.
- **Kit** (petites modifications + tests, `KitResultAdditionsTest`) : `SubScreen(floatingAction = …)` branche `FloatingBottomAction` (dégradé, élévation, contenu arrêté au-dessus de l'action, pas de double marge clavier, message éphémère au-dessus de l'action) ; `SegmentedBlock` (surface libre d'un groupe connecté) ; `NutrientBadge(showName = false)` (forme seule quand le mot est écrit à côté). **À signaler** : d'autres tickets d'écran (066, 069, 072, 074, 075, 077) auront besoin de `SubScreen` + `FloatingBottomAction` ; ils peuvent réutiliser `floatingAction` (le premier mergé gagne).
- Hors périmètre, à signaler : commit `3e5bcf5` corrigeait `KitCatalog.kt` (icône `ic_session` supprimée au 062) ; remplacé par le correctif de la branche d'intégration (`803f48a`) lors de la fusion, le fichier est identique à `integration/024-etape2`.

### Libellés renommés (tests mis à jour dans cette PR)
| Avant | Après | Tests |
|---|---|---|
| « 35 g/h » (`result_per_hour_g`, un seul texte) | chiffre « 35 » et unité « g/h » séparés dans la forme, segment lu d'un bloc avec « Glucides » | `NewSessionFlowTest` |
| « Comment c'est calculé » (`result_how`, bouton) | lien « Après l'effort et hypothèses » (`result_j_more`) ; le titre de l'écran de détail reste « Comment c'est calculé » | `NewSessionFlowTest` |
| « • Forte chaleur… » (puce dans une carte) | texte du moteur inchangé, sans puce, dans un `InfoBlock` | `NewSessionFlowTest` |
| « ⓘ Météo inconnue… » | même phrase, icône d'info à la place du caractère | `IntervalsDirectResultTest` |
| « Modifier les paramètres » / « Modifier la séance » (`result_edit_parameters`, `session_edit`) | « Modifier » (`result_j_edit`), même action | `IntervalsDirectResultTest`, `SessionEditScreenTest` |

Les chaînes `result_edit_parameters`, `session_edit`, `result_how`, `result_per_hour_*`, `result_total_*`, `result_assumptions`, `detail_hydration` restent dans `strings*.xml` (`session_edit` sert à l'accueil) ; les inutilisées seront nettoyées au 080. Aucun test retiré.

### Hypothèses (à valider par le PO / le porteur)
1. Avertissements en `Safety` (corail) : eau limitée par la sueur (hyponatrémie) et perte de poids au-delà du toléré ; tous les autres en `Warning` (jaune). Textes de santé inchangés.
2. « Après l'effort » (récupération) et les hypothèses quittent le résultat pour le détail, suivant la planche (lien « Après l'effort et hypothèses ») ; le conseil du résultat reprend les conditions retenues et la phrase « Ce sont des estimations… » (pas de nouveau conseil métier inventé).
3. Une seule étape de navigation « détail » existe (ViewModel inchangé) : le lien ouvre l'écran « Comment c'est calculé », qui commence par « Après l'effort » et « Hypothèses retenues ».
4. Saisie manuelle : le titre est le sport (pas de nom de séance) ; « Modifier » ramène au formulaire comme le retour.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.ResultScreen*" --tests "app.fuel.ui.components.KitResultAdditionsTest"` : CA1 (360 × 780, segments au-dessus de l'action, avec Intervals.icu et chaleur), CA2 (taille de l'unité), CA3 (ordre totem → avertissement → conseil), CA4 (présentation en ligne à 200 %), CA5 (valeurs alignées à droite, dans l'écran à 200 %), CA6 (actions).
- Parcours existants : `NewSessionFlowTest`, `IntervalsDirectResultTest`, `SessionEditScreenTest`, `Calculating*Test`, `ThemeJTextOverflowQaTest` (résultat à 200 %).
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.ResultCaptureTest"` → `docs/captures/065-{resultat,resultat-chaleur,resultat-enregistre,resultat-intervals,detail}-{clair,sombre,clair-200,sombre-200}-{avant,apres}.png` (40 fichiers, 360 × 780 dp).
- Sur le S25 : nouvelle séance → Calculer (résultat, « Modifier », « Enregistrer la séance », lien vers le détail) ; séance de l'accueil Intervals.icu ; séance enregistrée → « Composer le ravito » ; à 33 °C, avertissement de chaleur au-dessus du conseil.

### Accord du porteur
À recueillir après installation sur le S25.

## Revue + QA (02/12/2026)

**Verdict : favorable, sous réserve des décisions du PO (BUG-117, hypothèses 1 et 2) et de l'accord du porteur sur le S25.** Détail : `docs/tests.md` §57.

- Commit `3edaa59` vérifié : déplacement pur (seuls `private` → `internal` de `MessageCard` et `BottomAction`, en-tête, imports) ; `NewSessionScreens.kt` n'est plus touché ensuite.
- Kit : `SubScreen(floatingAction)` sûr, pas de double marge clavier (`MainScaffold` consomme ses encarts, aucun `imePadding` sur le contenu) ; `SegmentedBlock` et `NutrientBadge(showName = false)` n'affectent aucun appel existant.
- Textes de santé : inchangés (aucune chaîne du moteur modifiée, affichage mot pour mot vérifié). « Après l'effort » et hypothèses : rien de perdu, tout est au détail (un appui de plus).
- Libellés renommés (« Modifier », lien « Après l'effort et hypothèses ») : tests mis à jour, aucun test retiré.
- CA1 à CA6 : OK (§57, Q-065-4 à Q-065-11).
- **Corrigé en QA** : à 200 %, le détail du calcul coupait des libellés au milieu d'un mot (« Minimu|m d'eau », « Travail mécaniq|ue par heure ») ; `SegmentRow` (kit) garde désormais au libellé au moins la largeur de son mot le plus long, sinon la valeur passe dessous. Test : `ResultScreenQaTest`.
- Bugs ouverts : **BUG-117** (moyen, décision PO) avertissements de santé sous le pli sur le résultat Intervals.icu, alors qu'ils étaient avant les chiffres (022) ; **BUG-118** (mineur) nom de la séance Intervals.icu en double (titre et bandeau).
- Hypothèse 1 (`Safety`) : pertinente pour la perte de poids au-delà du toléré ; discutable pour « eau limitée par la sueur » (garde-fou informatif, le corail peut inquiéter) : au PO.
- Tests ajoutés : `app/src/test/kotlin/app/fuel/feature/session/ResultScreenQaTest.kt` (7 tests, rendu natif).
- À vérifier sur le S25 : totem en plein soleil, paire flottante (ombre, dégradé), retour depuis le détail, séance Intervals.icu un jour chaud.

## Décisions du PO (02/12/2026)

Règle de tonalité retenue pour tout le résultat : **corail (`Safety`) = un risque pour la santé demeure même si l'on suit le conseil** ; **jaune (`Warning`) = le moteur a borné ou ajusté la valeur, ou un conseil de prudence accompagne une valeur déjà sûre**. Le corail reste rare pour garder sa force (un signal qui s'affiche souvent ne se lit plus).

1. **Hypothèse 1 — tonalités : modifiée.**
   - `EXPECTED_LOSS_ABOVE_TARGET` (« Même en suivant ces conseils, tu perdras probablement plus de … % de ton poids ») : **`Safety` (corail)**. Le plan ne couvre pas le risque : déshydratation au-delà du seuil toléré, baisse de performance et risque accru à la chaleur (ACSM, Sawka et al. 2007 ; consensus sur le seuil d'environ 2 % du poids).
   - `WATER_LIMITED_BY_SWEAT_LOSS` (« L'eau conseillée ne dépasse jamais ta perte de sueur estimée… ») : **`Warning` (jaune)**. C'est un garde-fou déjà appliqué : la valeur affichée est sûre, le texte explique pourquoi ne pas boire davantage. Le corail inquiéterait sans risque résiduel. Texte inchangé (il garde la mention de l'hyponatrémie, Hew-Butler et al. 2015).
   - `HEAT_STRESS` (forte chaleur) : **`Warning` (jaune)**, comme le prévoit la planche J ; sa **place** change (voir décision 3 et BUG-117).
   - Tous les autres avertissements du résultat (plafonds, bornes de tableau, sodium relevé, etc.) : `Warning`.
   - Pour mémoire, hors 065 : si les avertissements de plan (`PLANNED_WATER_ABOVE_SWEAT_LOSS`, « Risque d'hyponatrémie ») sont un jour mis en `InfoBlock` (composer le ravito), ils iront en `Safety` : là, le risque vient du plan de l'utilisateur.
   - **Critère** : `ResultScreenModel.warningVariant` renvoie `Safety` pour `EXPECTED_LOSS_ABOVE_TARGET` seulement, `Warning` pour tous les autres codes ; test JVM qui parcourt tous les `WarningCode`.

2. **Hypothèse 2 — « Après l'effort et hypothèses » au détail : acceptée**, sans résumé de récupération sur le résultat. La récupération ne sert pas pendant la séance et n'est pas un message de sécurité ; un appui de plus est acceptable. Conditions (déjà remplies par la réalisation, à garder) : le conseil « À savoir » du résultat reprend les conditions retenues (température, humidité, valeurs par défaut — HYD-1) et la phrase « ce sont des estimations » ; le lien s'intitule bien « Après l'effort et hypothèses » ; aucun avertissement du moteur ne part au détail (ils restent tous sur le résultat).

3. **BUG-117 — à corriger** : les avertissements de santé (`Safety` et forte chaleur) passent **au-dessus du totem**, sur tous les résultats (manuel et Intervals.icu) ; les autres restent sous le totem, au-dessus du conseil. CA3 est précisé en conséquence (détail et critères dans la fiche BUG-117).

4. **BUG-118 — à corriger** : le nom de la séance reste en titre ; le bandeau de source devient « Depuis Intervals.icu · sam. 1 juin 9:30 » (détail dans la fiche BUG-118).

Ces décisions ne changent aucun texte de santé. Relecture humaine qualifiée (Q12/R5) toujours recommandée avant publication pour l'ensemble des avertissements.

### Application des décisions du PO (developpeur, 02/12/2026)
- Décision 1 : `WATER_LIMITED_BY_SWEAT_LOSS` repasse en `Warning` ; seul `EXPECTED_LOSS_ABOVE_TARGET` reste `Safety` (test JVM sur tous les `WarningCode`).
- Décision 2 : rien à changer.
- Décisions 3 et 4 : BUG-117 et BUG-118 corrigés (voir leurs fiches). CA3 se lit désormais : avertissements de santé (`Safety`, forte chaleur) entre l'en-tête et le totem ; autres avertissements sous le totem, au-dessus du conseil. CA1 vaut sans avertissement de santé.
