# Ticket 046 — Ravito : « Proposer un plan » devient « Réinitialiser » une fois le plan proposé

- **Statut** : en revue — branche `feature/046-reinitialiser-plan` ; captures à valider par le porteur
- **Taille** : S
- **Dépendances** : 013 (composition du ravito), BUG-030 (proposition de plan)

## Besoin (porteur)
Sur l'écran de composition du ravito, après un appui sur **« Proposer un plan »**, le bouton se transforme en **« Réinitialiser »**. Un appui sur « Réinitialiser » **efface la liste des produits sélectionnés** et le bouton redevient « Proposer un plan ».

## Critères d'acceptation
- [x] CA1 : une fois le plan proposé, le bouton affiche « Réinitialiser » (icône + libellé, tutoiement si phrase, cible ≥ 48 dp).
- [x] CA2 : « Réinitialiser » vide la liste des produits du plan et remet les jauges à zéro. **Décision du porteur (30/11) : pas d'« Annuler » de 5 s.** Réinitialisation **immédiate, sans confirmation** (porteur, 30/11).
- [x] CA3 : une liste vide remet « Proposer un plan ». Si l'utilisateur modifie le plan proposé à la main, le bouton reste « Réinitialiser ».
- [x] CA4 : le comportement d'« Enregistrer » est inchangé. Une séance déjà enregistrée n'est modifiée en base qu'à l'enregistrement.
- [x] CA5 : tests (proposer puis réinitialiser, liste vidée à la main) ; captures `docs/captures/046-*.png`.

## Réalisation
- `FuelingUiState.proposed` (le plan en cours vient de « Proposer un plan ») et `showReset = proposed && lines.isNotEmpty()`. L'indicateur est gardé dans le `SavedStateHandle` avec le plan (clé `fueling_proposed`) : il survit à la mort du processus.
- `setLines` conserve l'indicateur tant que le plan n'est pas vide : + / −, ajout ou retrait à la main gardent « Réinitialiser » ; un plan vidé (à la main ou par « Réinitialiser ») le remet à faux, et un produit ajouté ensuite n'en refait pas une proposition.
- `FuelingViewModel.reset()` : plan vide, raisons de la proposition effacées, jauges recalculées (à zéro). Aucune écriture en base ; si la séance avait un plan enregistré, le plan vide est une modification non enregistrée (« Enregistrer » et confirmation de sortie inchangés).
- Choix à valider : **appliquer un modèle** remet « Proposer un plan » (le plan vient alors du modèle, plus de la proposition). Une proposition qui ne retient aucun produit, ou l'absence de favori, laisse « Proposer un plan ».
- Écran : bouton `OutlinedButton` pleine largeur, ≥ 48 dp, icône `ic_restart` (pictogramme Material « restart_alt », Apache 2.0, décoratif) + libellé « Réinitialiser » ; aide tutoyée sous le bouton : « Vide le plan pour repartir de zéro. La séance ne change qu'à l'enregistrement. »

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/fueling/FuelingViewModel.kt`
- `app/src/main/kotlin/app/fuel/feature/fueling/FuelingScreens.kt` (paramètre `onReset`, par défaut sans effet)
- `app/src/main/res/values/strings_fueling.xml` (`fueling_reset`, `fueling_reset_help`)
- `app/src/main/res/drawable/ic_restart.xml` (nouveau)
- `app/src/test/kotlin/app/fuel/feature/fueling/FuelingViewModelTest.kt` (4 tests 046)
- `app/src/test/kotlin/app/fuel/feature/fueling/FuelingScreenTest.kt` (1 test 046)
- `app/src/test/kotlin/app/fuel/feature/fueling/FuelingResetCaptureTest.kt` (nouveau, captures)

## Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` (vert).
- Tests ciblés : `./gradlew :app:testDebugUnitTest --tests "*FuelingViewModelTest*" --tests "*FuelingScreenTest*"` — proposer puis réinitialiser (base inchangée, jauges à zéro), plan proposé retouché puis vidé à la main, ajout manuel et modèle, mort du processus.
- Captures (non versionnées) : `FUEL_CAPTURES_DIR=<chemin>/docs/captures ./gradlew :app:testDebugUnitTest --tests "*FuelingResetCaptureTest" --rerun` → `046-avant-*`, `046-propose-*`, `046-reinitialise-*`, en `-clair` et `-sombre`.
- Sur l'appareil : séance prévue avec au moins un favori → Composer le ravito → « Proposer un plan » → le bouton devient « Réinitialiser » ; + / − sur une ligne → il reste « Réinitialiser » ; « Réinitialiser » → plan vide, jauges à 0, bouton « Proposer un plan » ; quitter sans enregistrer → la séance garde son ancien plan.

## Revue et QA (30/11/2026)

**Verdict : favorable**, aucun bug bloquant ; aucune fiche BUG ouverte.

### Revue
- Indicateur `proposed` cohérent : mis à vrai seulement par `propose()` (proposition non vide), gardé par `setLines` tant que le plan n'est pas vide (+ / −, ajout, retrait, mise à jour des produits BUG-031 qui garde aussi les raisons), remis à faux par `reset()`, un plan vidé ou un modèle appliqué ; sauvegardé dans le `SavedStateHandle` et relu seulement si le plan l'est aussi (pas d'indicateur orphelin).
- `reset()` passe par `setLines` : aucune écriture en base ; un plan enregistré réinitialisé est une modification non enregistrée (dialogue de sortie BUG-029 et « Enregistrer » inchangés) ; sans plan enregistré, rien à confirmer.
- Séance démarrée : `canSave` faux, `savePlan()` refusé, base inchangée (comme « Proposer un plan » avant 046).
- Textes tutoyés ; icône `restart_alt` Material (Apache 2.0, commentée comme les autres) ; icône décorative (`contentDescription = null`), taille 18 dp conforme ; aucune mention d'IA (code, fiche, commits).
- Remarques mineures (pas de bug, à trancher par le porteur si besoin) :
  - `FuelingViewModel.kt:337` : après « Enregistrer » d'un plan proposé, le bouton reste « Réinitialiser » ; en rouvrant l'écran (nouveau ViewModel), le même plan affiche « Proposer un plan ». L'indicateur décrit la session d'édition, pas le plan enregistré : conforme à la fiche, mais à connaître.
  - Séance démarrée (préexistant, hors 046) : « Proposer un plan » / « Réinitialiser » restent actifs alors que rien n'est enregistrable ; quitter déclenche « Quitter sans enregistrer le plan ? ».

### QA
- `./gradlew spotlessCheck lint test assembleDebug` : vert.
- Ajout de `app/src/test/kotlin/app/fuel/feature/fueling/FuelingResetQaTest.kt` (6 tests, verts) : proposer → réinitialiser → proposer à nouveau ; plan enregistré → réinitialiser → quitter ⇒ dialogue, séance inchangée ; → Enregistrer ⇒ plan vide en base ; rotation (bouton, aide, ≥ 48 dp) ; produit modifié (BUG-031) ; séance démarrée.
- CA1 à CA4 : vérifiés (voir `docs/tests.md` § 32). CA5 : tests présents ; captures `046-*` générées et relues (sombre), validation du porteur à faire.
- Non vérifié : essai sur S25.
