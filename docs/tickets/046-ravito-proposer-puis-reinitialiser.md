# Ticket 046 — Ravito : « Proposer un plan » devient « Réinitialiser » dès que le plan contient un produit

- **Statut** : en revue — branche `feature/046-reinitialiser-plan`, puis correctif `fix/046-reinitialiser-plan-existant` (nouvelle règle du porteur, 30/11) ; captures à valider par le porteur
- **Taille** : S
- **Dépendances** : 013 (composition du ravito), BUG-030 (proposition de plan)

## Besoin (porteur)
Sur l'écran de composition du ravito, après un appui sur **« Proposer un plan »**, le bouton se transforme en **« Réinitialiser »**. Un appui sur « Réinitialiser » **efface la liste des produits sélectionnés** et le bouton redevient « Proposer un plan ».

## Décision du porteur (30/11)
- Pas d'« Annuler » de 5 s ; réinitialisation **immédiate, sans confirmation**.
- **Nouvelle règle (30/11, après la première revue)** : « Réinitialiser » remplace « Proposer un plan » **dès que le plan contient un produit, quelle qu'en soit l'origine** : proposition, ajout à la main, modèle appliqué, ou plan déjà enregistré rouvert (par exemple depuis le bouton « Ravito » de l'accueil). Plan vide ⇒ « Proposer un plan ».

## Critères d'acceptation
- [x] CA1 : dès que le plan contient un produit, le bouton affiche « Réinitialiser » (icône + libellé, tutoiement si phrase, cible ≥ 48 dp).
- [x] CA2 : « Réinitialiser » vide la liste des produits du plan et remet les jauges à zéro. **Décision du porteur (30/11) : pas d'« Annuler » de 5 s.** Réinitialisation **immédiate, sans confirmation** (porteur, 30/11).
- [x] CA3 (révisé le 30/11) : le bouton dépend seulement du contenu du plan : au moins un produit ⇒ « Réinitialiser » (proposition, ajout à la main, modèle, plan enregistré rouvert), liste vide ⇒ « Proposer un plan ».
- [x] CA4 : le comportement d'« Enregistrer » est inchangé. Une séance déjà enregistrée n'est modifiée en base qu'à l'enregistrement.
- [x] CA5 : tests (proposer puis réinitialiser, liste vidée à la main) ; captures `docs/captures/046-*.png`.

## Réalisation
- `FuelingUiState.showReset = lines.isNotEmpty()` (règle du porteur du 30/11). Le bouton se déduit du plan, lui-même déjà gardé dans le `SavedStateHandle` : rien de plus à sauvegarder pour la mort du processus.
- Correctif `fix/046-reinitialiser-plan-existant` : l'indicateur `proposed` de la première version (bouton lié à l'origine « proposée ») et sa clé de sauvegarde `fueling_proposed` sont retirés, devenus inutiles.
- `FuelingViewModel.reset()` : plan vide, raisons de la proposition effacées, jauges recalculées (à zéro). Aucune écriture en base ; si la séance avait un plan enregistré, le plan vide est une modification non enregistrée (« Enregistrer » et confirmation de sortie inchangés).
- Appliquer un modèle qui retient au moins un produit affiche « Réinitialiser » ; une proposition qui ne retient aucun produit, l'absence de favori ou un modèle dont tous les produits ont été supprimés laissent « Proposer un plan ».
- Écran : bouton `OutlinedButton` pleine largeur, ≥ 48 dp, icône `ic_restart` (pictogramme Material « restart_alt », Apache 2.0, décoratif) + libellé « Réinitialiser » ; aide tutoyée sous le bouton : « Vide le plan pour repartir de zéro. La séance ne change qu'à l'enregistrement. »

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/fueling/FuelingViewModel.kt`
- `app/src/main/kotlin/app/fuel/feature/fueling/FuelingScreens.kt` (paramètre `onReset`, par défaut sans effet)
- `app/src/main/res/values/strings_fueling.xml` (`fueling_reset`, `fueling_reset_help`)
- `app/src/main/res/drawable/ic_restart.xml` (nouveau)
- `app/src/test/kotlin/app/fuel/feature/fueling/FuelingViewModelTest.kt` (5 tests 046)
- `app/src/test/kotlin/app/fuel/feature/fueling/FuelingScreenTest.kt` (1 test 046)
- `app/src/test/kotlin/app/fuel/feature/fueling/FuelingResetCaptureTest.kt` (nouveau, captures)

## Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` (vert).
- Tests ciblés : `./gradlew :app:testDebugUnitTest --tests "*FuelingViewModelTest*" --tests "*FuelingScreenTest*"` — plan enregistré rouvert ⇒ « Réinitialiser », proposer puis réinitialiser (base inchangée, jauges à zéro), plan vidé à la main, ajout manuel et modèle, mort du processus ; `FuelingResetQaTest`.
- Captures (non versionnées) : `FUEL_CAPTURES_DIR=<chemin>/docs/captures ./gradlew :app:testDebugUnitTest --tests "*FuelingResetCaptureTest" --rerun` → `046-avant-*`, `046-propose-*`, `046-reinitialise-*`, en `-clair` et `-sombre`.
- Sur l'appareil : séance prévue avec au moins un favori → Composer le ravito → « Proposer un plan » → le bouton devient « Réinitialiser » ; + / − sur une ligne → il reste « Réinitialiser » ; « Réinitialiser » → plan vide, jauges à 0, bouton « Proposer un plan » ; quitter sans enregistrer → la séance garde son ancien plan. Accueil → « Ravito » d'une séance au plan enregistré ⇒ « Réinitialiser » d'emblée.

## Revue et QA (30/11/2026)

**Verdict : favorable**, aucun bug bloquant ; aucune fiche BUG ouverte.

### Revue
- Indicateur `proposed` cohérent : mis à vrai seulement par `propose()` (proposition non vide), gardé par `setLines` tant que le plan n'est pas vide (+ / −, ajout, retrait, mise à jour des produits BUG-031 qui garde aussi les raisons), remis à faux par `reset()`, un plan vidé ou un modèle appliqué ; sauvegardé dans le `SavedStateHandle` et relu seulement si le plan l'est aussi (pas d'indicateur orphelin).
- `reset()` passe par `setLines` : aucune écriture en base ; un plan enregistré réinitialisé est une modification non enregistrée (dialogue de sortie BUG-029 et « Enregistrer » inchangés) ; sans plan enregistré, rien à confirmer.
- Séance démarrée : `canSave` faux, `savePlan()` refusé, base inchangée (comme « Proposer un plan » avant 046).
- Textes tutoyés ; icône `restart_alt` Material (Apache 2.0, commentée comme les autres) ; icône décorative (`contentDescription = null`), taille 18 dp conforme ; aucune mention d'IA (code, fiche, commits).
- Remarques mineures (pas de bug, à trancher par le porteur si besoin) :
  - `FuelingViewModel.kt:337` : après « Enregistrer » d'un plan proposé, le bouton reste « Réinitialiser » ; en rouvrant l'écran (nouveau ViewModel), le même plan affiche « Proposer un plan ». L'indicateur décrit la session d'édition, pas le plan enregistré : conforme à la fiche, mais à connaître.
  - *Levée par la nouvelle règle du 30/11 : le bouton ne dépend plus que du contenu du plan.*
  - Séance démarrée (préexistant, hors 046) : « Proposer un plan » / « Réinitialiser » restent actifs alors que rien n'est enregistrable ; quitter déclenche « Quitter sans enregistrer le plan ? ».

### QA
- `./gradlew spotlessCheck lint test assembleDebug` : vert.
- Ajout de `app/src/test/kotlin/app/fuel/feature/fueling/FuelingResetQaTest.kt` (6 tests, verts) : proposer → réinitialiser → proposer à nouveau ; plan enregistré → réinitialiser → quitter ⇒ dialogue, séance inchangée ; → Enregistrer ⇒ plan vide en base ; rotation (bouton, aide, ≥ 48 dp) ; produit modifié (BUG-031) ; séance démarrée.
- CA1 à CA4 : vérifiés (voir `docs/tests.md` § 32). CA5 : tests présents ; captures `046-*` générées et relues (sombre), validation du porteur à faire.
- Non vérifié : essai sur S25.

## Correctif « plan existant » (30/11/2026)
- Nouvelle règle du porteur : `showReset = lines.isNotEmpty()`, quelle que soit l'origine du plan.
- Indicateur `proposed` et clé `fueling_proposed` retirés du `FuelingViewModel` (plus aucun usage).
- Tests adaptés sans les affaiblir : `FuelingViewModelTest`. « Liste vidée à la main » vérifie maintenant « Réinitialiser » après chaque retrait tant qu'il reste un produit, puis « Proposer un plan » sur la liste vide, et « Réinitialiser » de nouveau après un ajout à la main. « Toute origine » couvre l'ajout à la main, le modèle appliqué et le modèle sans produit retrouvé. `FuelingResetQaTest` : un plan enregistré s'ouvre directement sur « Réinitialiser », sans « Proposer un plan » à l'écran.
- Test ajouté : `a saved plan reopened shows reset at once (046)` (plan enregistré rouvert ⇒ « Réinitialiser », séance sans plan ⇒ « Proposer un plan »).
- Captures `046-*` régénérées.
