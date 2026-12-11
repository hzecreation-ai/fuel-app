# BUG-217 — Triathlon : « À composer » reste affiché sur des plans composés et enregistrés

- **Statut** : En revue (corrigé le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : mineure (pastille trompeuse, aucune donnée perdue)
- **Ticket lié** : 085-d2 (sélecteur Vélo / Course de « Composer le ravito »)

## Constat (essai sur le S25, develop 74d553a)
Triathlon M, « Composer le ravito » : course composée (« Proposer un plan ») et enregistrée, puis vélo composé et enregistré. Le bouton du bas devient « Horaires des prises » (plans enregistrés), mais les deux cartes du sélecteur gardent la pastille « À composer ». Sur un autre triathlon (plans déjà dans la cible), les pastilles affichaient « Dans la cible ».

## Cause
Les pastilles ne sont **pas périmées** : elles sont recalculées à chaque changement (`SegmentFueling.status`, segment affiché recopié par `FuelingUiState.synced()`), vérifié par un test sur Room en mémoire (proposition, enregistrement, changement de segment, réouverture). La cause est la règle elle-même : `SegmentStatus.TO_COMPOSE` couvrait « plan vide **ou hors de la cible** ». Une proposition qui sort d'une jauge (dans la reproduction : eau au-dessus de la cible à cause du pas de 250 mL des boissons, ou glucides hors de la cible sur la course, cf. BUG-218) laissait donc « À composer » sur un plan composé et enregistré. Or « À composer » est, dans le design system (024), une invitation à composer un ravito **qui manque** ; l'accueil ne l'affiche plus dès qu'un plan est enregistré. Le triathlon XXL du BUG-220, dont la proposition tombe dans toutes les cibles, affichait bien « Dans la cible ».

## Correction
- `SegmentStatus.OFF_TARGET` (nouveau) : plan non vide mais une jauge hors de la cible (ou plan refusé par le moteur). `TO_COMPOSE` ne vaut plus que pour un plan vide.
- Pastille « Hors de la cible » (`fueling_tri_off_target_pill`), `StatusPillState.Warning` (jaune, triangle) : couleur + icône + mot, composant existant du design system, sans maquette nouvelle. Les jauges du segment affiché disent laquelle sort.
- `openingLeg` : ouverture sur le premier segment « À composer » **ou** « Hors de la cible » (comportement d'ouverture inchangé).
- À valider par le PO / le designer : le mot « Hors de la cible » et l'état jaune « à surveiller » (alternative : flèches « Sous la cible » / « Au-dessus » des jauges, plus longues pour une demi-largeur).

## Tests
- `TriathlonFuelingDefectsTest` « BUG-217 - run then bike composed and saved… » : parcours du porteur (course proposée et enregistrée, puis vélo) avec gel, boisson, eau et sel en favoris ; les deux segments sont `OFF_TARGET` (avant : `TO_COMPOSE`), et encore à la réouverture.
- `TriathlonFuelingDefectsTest` « BUG-217 - statuses… » : vide → « À composer » ; un gel sur le vélo → « Hors de la cible » ; « Réinitialiser » → « À composer » ; `openingLeg` ouvre sur un segment hors de la cible.
- `TriathlonFuelingScreenTest` « BUG-217 - saved plan out of target… » : après enregistrement, carte Vélo « Hors de la cible », carte Course « À composer » (une seule pastille « À composer »).
- Non-régression : `TriathlonFuelingViewModelTest`, `TriathlonFuelingScreenTest` (dont « Dans la cible »).

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonFuelingDefectsTest' --tests '*TriathlonFuelingScreenTest' --tests '*TriathlonFuelingViewModelTest'`
- Sur le S25 : triathlon M, composer et enregistrer course puis vélo. Chaque carte montre « Dans la cible » si toutes ses jauges sont dans la cible, sinon « Hors de la cible » ; « À composer » seulement pour un segment sans aucun produit.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/fueling/FuelingViewModel.kt`, `FuelingSegments.kt`
- `app/src/main/res/values/strings_triathlon.xml`
- Tests : `app/src/test/kotlin/app/fuel/feature/fueling/TriathlonFuelingDefectsTest.kt` (nouveau), `TriathlonFuelingScreenTest.kt`
