# Ticket 033 — Accueil : bouton flottant « + » avec menu

- **Statut** : en revue (développeur, 29/11/2026, branche `feature/033-accueil-bouton-plus`) — demande du porteur (29/11/2026) ; captures à valider par le porteur avant merge
- **Taille** : S
- **Dépendances** : 031 (accueil revu)
- **Réf.** : ENF-10, docs/design/principes.md

## Besoin (porteur)
Ajouter sur l'accueil un **bouton flottant « + »** pour créer une séance, et d'autres choses plus tard. Un appui ouvre un **petit menu**, qui ne contient pour l'instant qu'un seul élément : « Séance ».

## Critères d'acceptation
- [x] CA1 : bouton flottant « + » en bas à droite de l'accueil uniquement, aux couleurs de la palette validée, cible ≥ 56 dp, libellé « Ajouter » ; il ne masque pas le dernier élément de la liste (marge basse suffisante).
- [x] CA2 : un appui ouvre un petit menu ancré au bouton, avec un seul élément « Séance » (icône + texte, cible ≥ 48 dp) ; « Séance » ouvre la saisie d'une nouvelle séance (même destination que « Nouvelle séance ») ; retour système ou appui hors du menu ⇒ menu fermé.
- [x] CA3 : le menu se construit à partir d'une liste d'éléments, pour pouvoir en ajouter d'autres plus tard sans refonte.
- [x] CA4 : le bouton « Nouvelle séance » des accès rapides reste en place (pas de régression du 031).
- [x] CA5 : mode sombre, accessibilité minimale (CLAUDE.md) ; tests (ouverture du menu, navigation, fermeture) ; captures `docs/captures/033-*.png` (menu ouvert, clair et sombre).

## Réalisation (développeur, 29/11/2026)
- `feature/home/HomeAddMenu.kt` : `HomeAddItem` (libellé, icône, action), `homeAddItems(onNewSession)` qui construit la liste du menu (CA3, un seul élément « Séance » ⇒ même callback que « Nouvelle séance », donc même destination `NEW_SESSION_BASE`), `HomeAddButton` (`FloatingActionButton` 56 dp vert sapin `primary`/`onPrimary`, libellé « Ajouter », `DropdownMenu` M3 ancré, fond `surface`, icône `primary`, éléments ≥ 48 dp). Fermeture au choix, au retour système et à l'appui hors du menu (comportement par défaut du `DropdownMenu`).
- `HomeScreen.kt` : bouton posé dans le `PullToRefreshBox` en bas à droite (marge 16 dp), donc sur l'accueil uniquement ; marge basse de la liste portée à 88 dp (`HOME_FAB_CLEARANCE`) pour que le bouton ne masque pas les accès rapides. Pas de ré-indentation du contenu (limite les conflits avec le 015). `FuelApp.kt` inchangé.
- Ressources : `ic_add.xml` (Material « add »), `ic_session.xml` (Material « timer »), `strings_home_add.xml`.
- Tests `HomeAddButtonTest` (Robolectric) : liste du menu, bouton libellé ≥ 56 × 56 dp et menu fermé au départ, ouverture avec « Séance » ≥ 48 dp, « Séance » appelle `onNewSession` et ferme le menu, retour système et appui hors du menu ⇒ fermé sans navigation, « Nouvelle séance » toujours présent (CA4). Le retour et l'appui extérieur sont envoyés à la fenêtre du popup (`PopupWindows.kt`, réflexion sur `WindowManagerGlobal`, Espresso n'étant pas dans les dépendances de test).

## Comment tester
- `./gradlew spotlessCheck lint test assembleDebug`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures ./gradlew :app:testDebugUnitTest --tests "*HomeAddMenuCaptureTest"` ⇒ `docs/captures/033-accueil-menu-plus-clair.png`, `033-accueil-menu-plus-sombre.png` (dossier ignoré par git). Le menu (fenêtre popup) est redessiné par-dessus l'écran ; l'ombre n'apparaît pas dans la capture logicielle.
- Sur téléphone : accueil ⇒ « + » en bas à droite ⇒ « Séance » ⇒ saisie d'une nouvelle séance ; retour ou appui ailleurs ferme le menu ; faire défiler jusqu'en bas : « Mes produits / Mon historique » restent visibles au-dessus du bouton ; le bouton n'apparaît pas sur les autres onglets.

**Décision du porteur (30/11/2026)** : le bouton « Nouvelle séance » des accès rapides est conservé, à côté du bouton « + ».
