# Ticket 062 — Coque de navigation J : barre flottante, « + » contextuel, barre masquée sur les détails

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : M
- **Dépendances** : 056, 057 (058 souhaitable pour la barre du haut, sinon `FuelButton` repris au 080)
- **Réf.** : ticket 024 (Q2 et Q10 validées le 01/12/2026) ; ADR 009 (J4) ; `docs/design/024-j-specs.md` §2 ligne `FloatingNavBar`, §1.5, §3 (barre du haut des écrans de détail), §4 ; tickets 033, 038, BUG-029, BUG-055 ; architecture §7
- **Parallélisme** : en même temps que 058, 059, 060, 061. Doit être mergé **avant** 063, 071, 073, 078 (il touche les écrans racines).

## Objectif
Mettre en place la navigation de J : barre flottante à 4 onglets avec le « + » accolé, visible seulement sur les 4 écrans racines, et la nouvelle barre du haut des écrans de détail.

## Périmètre
- `ui/components/FloatingNavBar.kt` : 4 onglets (icône 24 dans un indicateur 56 × 32, libellé 12 sp ; actif : indicateur citron, libellé gras), « + » accolé (60 × 64), hauteur 64 à 12 dp du bas, élévation 6 ; échelle de police plafonnée à 130 %.
- `ui/FuelApp.kt` (`MainScaffold`) :
  - barre dessinée **par-dessus** le contenu, affichée seulement sur `home`, `history`, `products`, `settings` ; masquée partout ailleurs (sous-écrans, formulaires, séance en cours) ;
  - `LocalBottomBarClearance` : 96 dp + encart système sur un écran racine, 0 ailleurs ;
  - « + » : ouvre « Nouvelle séance » depuis Accueil, Historique et Réglages ; ouvre le choix du type de produit depuis Produits ;
  - la logique d'onglets (`openTab`, piles gardées, BUG-055) reste ; la boîte « modifications non enregistrées » au changement d'onglet (BUG-029) est retirée si elle devient inatteignable (à démontrer par les tests).
- `ui/components/SubScreen.kt` : barre du haut de J (bouton retour 44 dp dans une cible 48, titre `titleMedium`), contenu défilant, emplacement de l'action du bas (`FloatingBottomAction` de 058 si disponible).
- Écrans racines, modifications **minimales** : marge de fin de liste = `LocalBottomBarClearance` (`HomeScreen.kt`, `HistoryScreens.kt`, `ProductsScreens.kt`, `SettingsScreens.kt`) ; `HomeScreen.kt` : retrait du bouton « Nouvelle séance » et du « + » contextuel ; `HomeAddMenu.kt` supprimé ; `ProductsScreens.kt` : le choix du type s'ouvre aussi sur demande de la coque (paramètre ajouté avec valeur par défaut).
- Libellés : le « + » garde la description actuelle du « + » de l'accueil (`home_add`) sur les onglets Accueil, Historique, Réglages ; une description propre sur Produits (« Nouveau produit »).

## Hors périmètre
Restyle du contenu des écrans (063 et suivants).

## Critères d'acceptation
- [ ] CA1 : la barre est visible sur les 4 écrans racines et absente de tout autre écran (test Compose qui parcourt les routes).
- [ ] CA2 : le dernier élément de chaque écran racine n'est jamais caché par la barre en fin de défilement (test Compose sur une longue liste : dernier élément entièrement visible au-dessus de la barre).
- [ ] CA3 : « + » ouvre « Nouvelle séance » depuis Accueil, Historique et Réglages ; le retour ramène à l'onglet d'origine ; depuis Produits, il ouvre le choix du type puis l'éditeur (tests Compose).
- [ ] CA4 : onglet actif repérable sans la couleur (indicateur + libellé gras) ; cibles ≥ 48 dp ; libellés des onglets inchangés.
- [ ] CA5 : sur chaque formulaire qui suit les modifications non enregistrées (profil, nouvelle séance, modification, ravito, horaires, éditeur de produit, ressenti), le **retour** garde la protection actuelle (test par écran, existant ou ajouté).
- [ ] CA6 : séance en cours : toujours plein écran, sans barre (inchangé).
- [ ] CA7 : barre du haut de J sur tous les sous-écrans, flèche retour libellée « Retour » (texte actuel).

## Tests existants impactés (à adapter dans cette PR, liste à compléter au démarrage)
- Bouton « Nouvelle séance » et « + » contextuel de l'accueil (033, 038) : `HomeAddButtonTest`, `HomeAddButtonVisibilityTest`, `HomeAddButtonVisibilityQaTest`, `HomeAddMenuCaptureTest`, `HomeAddButtonVisibilityCaptureTest`, et les tests qui touchent « Nouvelle séance » pour ouvrir le formulaire (`FuelAppTest`, `ProductDuplicateNavigationTest`, `HomeUpcomingScreenTest`, `HomeLiveCardQaTest`, `HomePlannedCard*Test`, `AccessibilityAudit*Test`…) : ouverture par le « + » de la barre. Les tests de visibilité au défilement (038) sont **retirés** : fonction remplacée par décision du porteur (Q10) ; raison notée ici et dans `docs/tests.md`.
- Changement d'onglet depuis un sous-écran (BUG-029, BUG-055) : `TabStackQaTest`, `ProductDuplicateNavigationTest`, `FuelAppTest` : scénarios réécrits (barre absente du sous-écran, retour, puis changement d'onglet depuis la racine) ; garder la vérification des piles d'onglets.

## Captures et validation du porteur
- Captures avant / après, clair et sombre : les 4 écrans racines (barre), un sous-écran (barre du haut, pas de barre d'onglets) → `docs/captures/062-*.png`.
- Installation sur le S25 : navigation complète, « + » sur chaque onglet, retour système ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 01/12/2026)

### Code
- `ui/components/FloatingNavBar.kt` (nouveau) : `FloatingNavBar(tabs, addDescription, onAdd)` et `FloatingNavTab`. Pilule `surfaceContainerHigh`, coins `radiusOuter`, élévation 6 ; onglets de rôle « onglet » (`selectable`, `Role.Tab`, cible = cellule entière ≥ 64 × 48), indicateur 56 × 32 (`primary` / icône `onPrimary` si actif, sinon invisible), libellé `labelSmall` 12 sp, **gras si actif** ; « + » `FloatingActionButton` 60 × 64, coins `radiusFab`, `primary`. Échelle de police plafonnée à 130 % dans la barre ; un libellé trop large rétrécit (10 sp mini) au lieu d'être coupé. `LocalBottomBarClearance` (0 par défaut) défini ici.
- `ui/FuelApp.kt` (`MainScaffold`) : plus de `NavigationBar` dans le `Scaffold` ; la barre est dessinée par-dessus le `NavHost` (12 dp du bas) **seulement si la route courante est `home`, `history`, `products` ou `settings`**. Chaque destination racine est enveloppée dans `RootScreen`, qui fournit `LocalBottomBarClearance = 96 dp`. « + » : `navigate(home/new-session)` sur Accueil, Historique, Réglages (la séance s'empile sur l'onglet d'origine, le retour y ramène) ; dans Produits, demande le choix du type à la liste (`productAddRequested`, acquitté par la liste). Description du « + » : `home_add` (« Ajouter ») ou `nav_add_product` (« Nouveau produit », `strings_navigation.xml`).
- **BUG-029 retirée** : la confirmation au changement d'onglet (`pendingTab`, `TrackUnsaved`, registre `unsaved`, textes `leave_unsaved_*`) est supprimée, devenue inatteignable (pas de barre hors des racines, démontré par `NavigationShellTest` CA1). `openTab` simplifié (appelé depuis une racine seulement) ; règle BUG-055 conservée (l'accueil n'est jamais restauré, les autres onglets gardent leur état) ; `popIfCurrent` inchangé.
- `ui/components/SubScreen.kt` : barre du haut de J maison (56 dp, flèche dans une cible 48 avec voile de 44 dp, libellé « Retour », titre `titleMedium` qui passe à la ligne, sémantique de titre). L'emplacement `bottomBar` reste l'action du bas (`FloatingBottomAction` du 058 pas encore fusionné).
- Écrans racines (minimum) : `HomeScreen.kt` (paramètre `onNewSession`, bouton « Nouvelle séance » et « + » contextuel retirés, marge de fin = `max(16, clearance)`), `HomeAddMenu.kt` supprimé ; `HistoryScreens.kt` (`contentPadding` bas) ; `ProductsScreens.kt` (`contentPadding` bas, paramètres `typeChoiceRequested` / `onTypeChoiceHandled` avec valeur par défaut) ; `SettingsScreens.kt` (espace final = clearance ; commentaire du profil).
- **Hors liste du ticket, signalé** : `feature/home/UpcomingTiles.kt` (`UpcomingWeekScreen`, « Tout voir ») passe sur `SubScreen` pour avoir la barre du haut de J (CA7) ; c'était le seul sous-écran avec sa propre flèche. Textes retirés : `home_new_session`, `home_add_session`, `leave_unsaved_*`.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.NavigationShellTest" --tests "app.fuel.ui.FuelAppTest" --tests "app.fuel.ui.TabStackQaTest" --tests "app.fuel.ui.ProductDuplicateNavigationTest" --tests "app.fuel.ui.HomeRecordNavQaTest" --tests "*ScheduleBackProtectionTest"`.
- Sur téléphone : chaque onglet montre la barre ; tout sous-écran (y compris Nouvelle séance, éditeur, séance en cours) n'en a pas ; « + » depuis Historique puis retour ⇒ Historique ; « + » dans Produits ⇒ choix du type ; fin de chaque liste racine visible au-dessus de la barre.

### Tests
- **Nouveau** `NavigationShellTest` (360 × 640) : CA1/CA6 (parcours de 18 écrans : barre sur les 4 racines, absente partout ailleurs dont séance prête), CA2 (après défilement complet, bas du dernier élément ≤ haut de la barre sur les 4 racines ; vérifié en remplaçant la marge par 4 dp : le test échoue), CA3 (« + » depuis Réglages), CA4 (libellés inchangés, état sélectionné, cibles ≥ 48 dp, description « Nouveau produit »).
- CA3 aussi dans `FuelAppTest` (« + » de l'accueil, « + » de Produits ⇒ type ⇒ éditeur, pas de réouverture au retour) et `TabStackQaTest` (« + » depuis Historique ⇒ retour à Historique).
- CA5 (retour protégé) : profil `ProfileScreenTest` et ravito `FuelingResetQaTest` (existants, inchangés) ; éditeur de produit `ProductDuplicateNavigationTest` (retour ⇒ dialogue, « Annuler » reste, « Abandonner » sort, aussi après rotation) ; horaires **ajouté** `ScheduleBackProtectionTest`. **Nouvelle séance, modification et ressenti n'ont aujourd'hui aucune confirmation au retour** (seule la confirmation BUG-029 au changement d'onglet les protégeait) : comportement conservé et documenté (`HomeRecordNavQaTest` : retour du ressenti ⇒ fermé sans enregistrer). Voir « Points ouverts ».
- **Réécrits** (barre absente du sous-écran, sortie par le retour, puis changement d'onglet depuis la racine ; piles vérifiées) : `TabStackQaTest`, `ProductDuplicateNavigationTest` (dont BUG-055 : retour pressé pendant l'enregistrement, la liste reste affichée), `HomeRecordNavQaTest`, `FuelAppTest`. `HomeLiveCardQaTest` : carte de séance en cours et « + » de la barre sans chevauchement.
- **Retirés** (fonction remplacée par décision du porteur, Q10) : `HomeAddButtonTest`, `HomeAddButtonVisibilityTest`, `HomeAddButtonVisibilityQaTest`, `HomeAddMenuCaptureTest`, `HomeAddButtonVisibilityCaptureTest`, audit du menu « Ajouter » (`AccessibilityAuditExtraScreensTest`) ; raison notée dans `docs/tests.md` § 23 (et Q-TE8, Q-AC6).
- Adaptés : appels `HomeScreen(onNewSession = …)` retirés (≈ 25 tests), vérifications « Nouvelle séance » de l'accueil (`HomePlannedCard*Test`, `HomeUpcomingScreenTest`), `AccessibilityAuditTest` (« Nouvelle séance » par le « + »), flèche de la semaine hors zone défilante.
- Suite complète `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : verte ; 1 081 tests `:app`, 0 échec (61 ignorés : captures).

### Captures (dossier `docs/captures/`, ignoré par git)
`062-{avant,apres}-{clair,sombre,clair-200}-{accueil,historique,produits,produits-fin,reglages,sous-ecran}.png` (411 dp). Commande : `FUEL_CAPTURES_DIR=docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "*NavigationShellCaptureTest"`.

### Hypothèses et points ouverts
- **Encart système** : le `Scaffold` principal retire déjà l'encart du bas (le contenu s'arrête au-dessus de la barre de navigation système) ; la barre est à 12 dp de ce bord et la marge de fin vaut 96 dp depuis ce bord, soit « 96 dp + encart » depuis le bas de l'écran. Le contenu ne défile donc pas sous la zone de gestes système. Pas de dégradé de 32 dp sous la barre (§1.6) : il aurait recouvert le bas du dernier élément ; à revoir avec le designer si souhaité.
- **Élément amené juste en bas d'une liste racine** (`performScrollTo`, accessibilité) : il peut se retrouver sous la barre ; les tests qui cliquent un élément de liste racine utilisent l'action de clic sémantique. Sans effet pour un doigt (on fait défiler).
- **À trancher (PO / porteur)** : Nouvelle séance, Modifier la séance et Ressenti n'ont pas de confirmation au retour ; avant le 062, seul le changement d'onglet demandait confirmation. Avec la barre masquée, aucune perte par changement d'onglet n'est possible, mais le retour ferme sans demander (comportement inchangé). Faut-il ajouter une confirmation au retour (ticket à part) ?
- En clair, la pilule (`surfaceContainerHigh` `#F1F2EE` sur fond `#F4F5F0`) se détache surtout par son ombre, que Robolectric ne dessine pas ; à juger sur le S25.
- Le diff de `FuelApp.kt` est gros surtout par réindentation (le `NavHost` est passé dans une `Box`) : `git diff -w` pour le relire.

## Revue + QA (01/12/2026)

Une seule passe sur `4c2988f` (worktree de revue), `git diff -w` relu en entier ; détail des cas dans `docs/tests.md` § 54.

### Revue de code
- **Navigation** : `openTab` simplifié correctement (appelé seulement depuis une racine) ; BUG-055 conservé (l'accueil n'est jamais restauré : `saveState = !onHome` ; les autres racines gardent leur état, vérifié par un filtre de l'Historique conservé, QA-NS04). `popIfCurrent` inchangé, couvert par `ProductDuplicateNavigationTest` (retour pendant l'écriture). « + » hors Produits : `navigate(home/new-session)` s'empile sur l'onglet d'origine ; la suite (ravito, horaires, démarrage avec `popUpTo(home)`) reste cohérente. « + » de Produits : drapeau `rememberSaveable` acquitté par la liste, se rouvre à chaque appui (QA-NS03).
- **BUG-029** : retrait justifié (inatteignable, CA1 le prouve) ; le registre `unsaved`, `TrackUnsaved` et les textes `leave_unsaved_*` partent proprement.
- **`LocalBottomBarClearance`** : fourni par `RootScreen` sur les 4 racines seulement, 0 ailleurs ; utilisé en marge de fin par les 4 écrans. Hypothèse « encart système déjà retiré par `MainScaffold` » exacte (le `Box` reçoit `innerPadding` et le consomme).
- **Tests retirés / réécrits** : raisons justes (fonction supprimée par le porteur, Q10 ; dialogue inatteignable). Aucun comportement utile perdu, sauf la protection de saisie au changement d'onglet pour Nouvelle séance, Modifier la séance et Ressenti, qui n'ont pas de confirmation au retour (**état noté pour le PO**, pas un bug du 062 : comportement du retour inchangé).
- **Hypothèses de la fiche** : marge du bas et zone de gestes, pas de dégradé, clic sémantique dans les tests, `UpcomingTiles.kt` passé sur `SubScreen` (hors liste mais nécessaire au CA7) : acceptées.
- **Compatibilité** : fusion d'essai avec `develop` (061) sans conflit de code, garde-fou 061 vert sur la fusion ; seul `docs/tests.md` risque un conflit de fin de fichier (§ 50 du 061 et § 54 ajoutés tous deux en fin) : garder les deux. Fusion d'essai avec 058, 059, 060 : sans conflit textuel. Point d'intégration à suivre avec 058 : `FloatingBottomAction` (encarts `navigationBars ∪ ime`) dans l'emplacement `bottomBar` de `SubScreen`, dont le contenu applique déjà `imePadding`.
- **Corrigé en QA** : `res/drawable/ic_session.xml` supprimé (devenu inutilisé avec le menu « Ajouter », avertissement lint `UnusedResources` ajouté par le 062).
- Captures `062-*` regardées : barre et « + » corrects en clair, sombre et 200 % ; fin de liste Produits visible au-dessus de la barre ; barre du haut de J sur « À propos ». En clair, la pilule se détache à peine du fond (ombre absente sous Robolectric) : à juger sur le S25.

### QA
- CA1 : OK. CA2 : OK. CA3 : OK. CA4 : OK (et à 200 % sur 360 dp : libellés entiers, cibles ≥ 48 dp, QA-NS01, mutation du plafond 130 % détectée). CA5 : OK pour profil, ravito, horaires, éditeur ; **Nouvelle séance, Modifier la séance, Ressenti sans protection au retour** (état inchangé, décision PO). CA6 : OK. CA7 : OK (titre long à 200 % passe à la ligne, QA-NS02).
- Ajouté : `app/src/test/kotlin/app/fuel/ui/NavigationShellQaTest.kt` (QA-NS01 à QA-NS05).
- Suite complète `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : verte ; appli 1 086 tests (61 ignorés : captures), 0 échec.
- Non vérifié : S25 (ombre de la pilule en clair, zone de gestes, retour système, accord du porteur).
- Bugs : aucun ouvert (BUG-110 et BUG-111 non utilisés).

**Verdict : favorable au merge**, sous réserve de l'essai sur le S25 et de l'accord du porteur ; décision PO à prendre à part sur la protection au retour de Nouvelle séance, Modifier la séance et Ressenti.
