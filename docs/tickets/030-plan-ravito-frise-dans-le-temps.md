# Ticket 030 — Présentation visuelle du plan de ravito : frise dans le temps avec icônes des produits

- **Statut** : en revue — branche `feature/030-frise-ravito` (29/11/2026) ; demande du porteur (29/11/2026) ; **par le temps, pas par la distance** (décision du porteur, 29/11) ; capture validée par le porteur avant merge
- **Taille** : M
- **Dépendances** : 014 (horaires), 028 (boissons/hydratation), 029 (types de produits), 026 (style des graphiques)
- **Réf.** : RAV-4, ENF-10, ENF-12

## Besoin (porteur)
Retravailler la présentation du plan de ravito avec un affichage « sympa » : **une ligne qui représente la durée de la séance**, avec les **icônes des produits** (gel, barre, boisson, pastille…) placées aux **moments des prises**.

## Critères d'acceptation
- [x] CA1 : frise horizontale (défilable si longue) de 0:00 à la fin de la séance, graduée en temps (et heures réelles si le départ est connu) ; chaque prise est un point avec l'icône du type de produit (badge si plusieurs produits) à sa minute ; l'hydratation continue (028) est représentée discrètement (ex. jalons « bidon fini »).
- [x] CA2 : toucher un point ⇒ détail « 0:40 · 11:25 : gel + boire » (produits, glucides, eau, sodium).
- [x] CA3 : la liste détaillée actuelle reste accessible (bascule « Frise / Liste »).
- [ ] CA4 : style original (palette validée, icônes propres à l'appli), mode sombre, cibles ≥ 48 dp ; capture `docs/captures/030-*.png` validée par le porteur.
- [x] Tests : placement et regroupement des icônes sur la durée, bascule frise/liste.

## Hors périmètre
Frise par distance (écartée par le porteur), placement sur un tracé GPX (V2).

CA4 : fait côté code (palette, icônes 032, mode sombre, cibles ≥ 48 dp) ; **reste la validation des captures par le porteur**.

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **Placement (logique pure, `feature/fueling/ScheduleTimeline.kt`)** : `ScheduleTimeline.layout(durée, prises, largeur dispo, repères)` → largeur de la frise, échelle, points, graduations, repères.
  - Échelle : la frise remplit l'écran et garde au moins **3,2 dp/min** (20 min = 64 dp) ; au-delà de l'écran elle **défile** (3 h ≈ 630 dp) ; plafond 4 800 dp pour une séance très longue (48 h comprimée).
  - Marges de chaque côté : une prise à **0:00** ou à **la fin** reste entière ; une prise hors séance (modif manuelle) est bornée.
  - **Chevauchement** : deux prises à moins de 52 dp (point 48 dp + 4) passent sur une 2ᵉ rangée ; sans rangée libre, la prise rejoint le point le plus proche (point **regroupé**, « +N », détail de toutes ses prises au toucher).
  - **Graduations** : pas le plus fin parmi 5/10/15/20/30/60/120… min laissant ≥ 64 dp entre deux libellés ; 0:00 et l'arrivée toujours graduées, graduation trop proche de l'arrivée retirée.
  - `intakeProducts` : produits d'une prise, principal d'abord (même règle que l'enregistrement : glucides, eau, sodium), quantités cumulées ; une prise relue de la séance (`r<n>`) est rattachée à son produit principal enregistré.
- **Écran Horaires (`ScheduleTimelineView.kt`, `ScheduleScreens.kt`)** :
  - **Bascule « Frise / Liste »** (boutons segmentés ≥ 48 dp, couleurs de la palette) sous le titre « Prises » ; **frise par défaut**, liste du ticket 014 inchangée derrière « Liste » (CA3). Choix et prise touchée gardés à la rotation (`rememberSaveable`).
  - **Frise (CA1)** : ligne du temps de 0:00 à l'arrivée (en gras), graduée en temps de séance et en **heure réelle** (départ prévu) ; un point de 48 dp par prise = pastille `ProductIconBadge` du produit principal + pastille « +N » (autres produits ou prises regroupées) ou « ×2 » (quantité) ; tige vers la ligne du temps ; la 2ᵉ rangée n'occupe de place que si elle sert.
  - **Hydratation continue (028)**, discrète : bande claire sous les heures, de 0:00 à la fin, avec un repère par contenant fini (pastille du bidon + numéro) ; légende « boisson bue en continu, ~56 mL toutes les 10 min ; chaque pastille numérotée marque un bidon fini » (flasque en course / trail). Sortie courte ou plan sans boisson : pas de bande.
  - **Détail (CA2)** : toucher un point ⇒ carte sous la frise « 1:00 · 10:30 : Barre 40 g + Pastille de sel + boire », pastilles et noms des produits (quantité), glucides · eau · sodium, « Boire aussi ~56 mL (2 à 4 gorgées) », contenant fini à ± 3 min (« Bidon 1 (500 mL) fini vers 1:30 »), alerte fenêtre sans glucides le cas échéant, **Déplacer / Supprimer** (mêmes actions que la liste), « Fermer le détail ». Retoucher le point referme le détail.
  - Accessibilité minimale : point = un bouton libellé (« Prise à 0:40 · 10:10 : Gel 25 g + boire. Afficher le détail. »), état « Détail affiché », frise et repères décrits ; cibles ≥ 48 dp ; contrastes de la palette (clair / sombre).
- `ScheduleUiState.restoredKeys` (ViewModel) : prise relue → produit principal, pour l'icône d'un échéancier rechargé depuis la séance.

### Écarts / points à valider
- **Captures à valider par le porteur** (CA4) : voir ci-dessous.
- La frise est la vue **par défaut** ; les tests existants de la liste (`ScheduleScreenTest`, `ProductIconDisplayTest`, `ProductIconQaTest`) appuient d'abord sur « Liste » (seule modification hors nouveaux fichiers).
- Les rappels « gorgées » (option 028) ne sont pas dessinés (seulement le rythme dans la légende), pour rester discret.
- La **liste** n'utilise pas `restoredKeys` : une prise rechargée y reste sans icône (comportement du 032 inchangé) ; à aligner si souhaité.
- Choix Frise/Liste non mémorisé d'une ouverture à l'autre (toujours Frise à l'ouverture).
- Hors périmètre : séance en cours (015), accueil (031).

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` (JBR d'Android Studio) : vert le 29/11/2026 (appli 409 tests, données 63, moteur 316, réseau 52 ; lint : 3 avertissements déjà connus).
  - Une exécution complète a eu une fois un échec `UncaughtExceptionsBeforeTest` dans `IntervalsDirectResultTest` (exception laissée par un test précédent), non reproduit à la relance : intermittent, sans lien apparent avec le ticket.
- Tests ajoutés : `ScheduleTimelineTest` (14, JVM : 3 h défilante, séance courte, prises à 0:00 et à la fin, prises hors séance, prises proches décalées puis regroupées, ordre, séance de 48 h comprimée, pas de graduation, graduation proche de l'arrivée, séance plus courte qu'un pas, repères hydratation, durée invalide, produits d'une prise, prise relue) ; `ScheduleTimelineScreenTest` (5, Compose : frise par défaut + bascule Liste/Frise, détail au toucher avec boire / valeurs / suppression, fermeture, icône du produit principal par point, prise relue).
- Captures : `FUEL_CAPTURES_DIR=$(pwd)/docs/captures ./gradlew :app:testDebugUnitTest --tests "*ScheduleTimelineCaptureTest"` ⇒ `docs/captures/030-frise-clair.png`, `030-frise-sombre.png` (détail de la prise de 1:00 ouvert), `030-liste-clair.png` (non versionnées, `.gitignore`).
- Manuel (non fait, pas d'émulateur) : séance vélo de 3 h, plan gels + barre + pastilles + 2 bidons, « Horaires des prises » : frise, défilement horizontal, toucher un point, « Liste » puis « Frise ».

### Fichiers
- Nouveaux : `app/src/main/kotlin/app/fuel/feature/fueling/ScheduleTimeline.kt`, `ScheduleTimelineView.kt`, `app/src/main/res/values/strings_timeline.xml` ; tests `ScheduleTimelineTest.kt`, `ScheduleTimelineScreenTest.kt`, `ScheduleTimelineCaptureTest.kt`, `app/src/test/kotlin/app/fuel/testing/TimelineFixtures.kt`.
- Modifiés : `ScheduleScreens.kt` (bascule, frise), `ScheduleViewModel.kt` (`restoredKeys`), tests de la liste (appui sur « Liste »).

## QA (29/11/2026)

Worktree de revue sur `7c4da2c` ; `./gradlew spotlessCheck lint test assembleDebug` (JBR) **vert** (appli 421 tests dont 7 ignorés, données 63, moteur 316, réseau 52 ; lint 0 erreur, 3 avertissements connus). Plan de test : `docs/tests.md` § 17.

| CA | Verdict | Preuve |
|---|---|---|
| CA1 | OK | frise 0:00 → arrivée, défilante (3 h, 6 h 30, 10 h), heures réelles si départ connu, aucune sinon (QA-FR07), passage de minuit (QA-FR04, QA-FR08) ; icône du produit principal + badge ; prises rapprochées décalées puis regroupées sans perte (QA-FR01, FR02, FR06) ; bande hydratation + repères « bidon fini », absents sans boisson (QA-FR11) |
| CA2 | OK, avec BUG-034 | détail « 1:00 · 10:30 : … + boire », produits, glucides/eau/sodium, gorgées, actions ; suppression de la prise affichée referme le détail (QA-FR09) ; **BUG-034** : après une renumérotation hors de la frise (ex. suppression dans la liste), c'est le détail d'une autre prise qui s'ouvre |
| CA3 | OK | bascule Frise / Liste, les modifications faites dans une vue se retrouvent dans l'autre (QA-FR12) |
| CA4 | Code OK, validation porteur en attente | palette et icônes 032, captures clair/sombre relues (lisibles, contrastes corrects), points et boutons ≥ 48 dp, libellés des points et repères (accessibilité minimale) |

Tests ajoutés : `app/src/test/kotlin/app/fuel/feature/fueling/ScheduleTimelineLayoutQaTest.kt` (5), `ScheduleTimelineQaTest.kt` (7 dont 1 `@Ignore` BUG-034).

Bugs : **BUG-034** (mineur) — `docs/tickets/BUG-034-frise-selection-suit-l-index-pas-la-prise.md`.

Remarques :
- Départ inconnu (composant seulement, inatteignable dans l'appli) : « 0:40 · 0:40 » répété dans le libellé et le titre du détail.
- `IntervalsDirectResultTest` intermittent : non reproduit (3 exécutions complètes vertes).
- Non vérifié : émulateur / appareil réel.

## Corrections après revue (développeur, 29/11/2026)
1. « Total séance » = prises + boisson bue en continu (mêmes totaux que la comparaison au plan), suivi de « dont boisson en continu : 1 000 mL · 60 g de glucides · 500 mg de sodium ».
2. Le détail de la frise se referme dès que l'échéancier change (recalcul, ajout, suppression, déplacement, depuis la liste comme la frise) : corrige **BUG-034**.
3. Produits ex-æquo d'une prise triés par identifiant, comme `toPlannedIntakes`.
4. Marge droite de la frise élargie de 10 dp (`TimelineGeometry.chipRoomDp`) : la pastille « +N » du dernier point n'est plus rognée.
5. Repère de bidon / flasque : heure réelle ajoutée (« Bidon 1 : fini vers 1:30 (11:00) »).
6. `startAtMs` non nul (le départ prévu est toujours connu) ; branches « départ inconnu » supprimées. Le test QA QA-FR07 qui couvrait ce cas a été retiré (`docs/tests.md`).
7. Tests ajoutés : totaux de séance, fermeture du détail (suppression, ajout, recalcul, déplacement), point regroupé « +N » qui détaille toutes ses prises.

Commit QA `85915e7` intégré ; `@Ignore` de BUG-034 retiré ; assertion de marge droite de `ScheduleTimelineLayoutQaTest` alignée sur le point 4.

Vérification complète : `spotlessCheck lint test assembleDebug` vert (appli 424 tests, données 63, moteur 316, réseau 52 ; lint : 3 avertissements connus). Une exécution précédente a échoué de façon intermittente sur des tests accueil / session (`Dispatchers.Main is used concurrently`, `UncaughtExceptionsBeforeTest`) : la cause est une coroutine de `ProductEditorViewModel` (`ProductsViewModels.kt:163`) qui continue après la fermeture de la base en mémoire d'un test produits. Hors ticket 030, à traiter à part.

Captures régénérées : `docs/captures/030-frise-clair.png`, `030-frise-sombre.png`, `030-liste-clair.png`.
