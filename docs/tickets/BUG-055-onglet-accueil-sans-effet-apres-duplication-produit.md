# BUG-055 — Onglet « Accueil » sans effet après la duplication d'un produit (non reproduit)

- **Statut** : en revue (branche `fix/BUG-055-accueil-apres-duplication`) — constat **non reproduit** ; pistes B, A et C corrigées après décision (30/11/2026) ; signalé par le porteur sur le S25 (30/11/2026)
- **Gravité** : majeure si confirmé (navigation bloquée)
- **Lié à** : BUG-029 (changement d'onglet et dialogue « Quitter sans enregistrer ? »), 027 et 029 (éditeur de produit, « Dupliquer »), 038 (accueil)

## Constat (porteur)
Après avoir **créé un produit en dupliquant un autre** (« Dupliquer » dans l'éditeur de produit), un appui sur l'onglet **Accueil** de la barre du bas ne faisait rien. Le porteur n'a pas réussi à reproduire le problème ensuite.

## Vérifié le 30/11 sur le S25 (develop @ 669a8cb), sans reproduction
- Journal Android : aucun plantage ni exception de l'appli.
- Produits → Accueil ; Historique → Accueil ; ouvrir un produit, revenir à la liste, puis Accueil : tout fonctionne.
- Produit modifié sans enregistrer, puis Accueil : le dialogue « Quitter sans enregistrer ? » s'affiche, et « Continuer » ramène à l'accueil.
- Piège possible : quand on modifie un produit, le **clavier reste ouvert et masque la barre d'onglets**. Un appui à cet endroit tombe sur le clavier, pas sur « Accueil ».

## Pistes à vérifier (non testées sur l'appareil, pour ne pas créer de données)
1. « Dupliquer », puis **« Enregistrer » la copie**, puis « Accueil ».
2. « Dupliquer », puis **« Accueil » directement**, avec la copie non enregistrée : le dialogue doit s'afficher.
3. Le marqueur « modifications non enregistrées » (`unsaved`, clé = entrée de la pile) peut-il rester vrai après l'enregistrement de la copie, ou rester attaché à une entrée encore présente dans la pile ?

## À faire
Écrire un test Compose couvrant les chemins 1 et 2 de bout en bout (`MainScaffold`). S'il échoue, corriger. Sinon, fermer comme non reproduit, avec la remarque sur le clavier.

## Analyse (30/11)
Le constat n'est **pas reproduit** : les tests de bout en bout des chemins 1 et 2 passent sur develop sans changement. La lecture du code et un test ont fait ressortir trois pistes (A, B, C), tranchées le 30/11 puis corrigées.

- **Marqueur `unsaved` (piste 3 de la fiche)** : `TrackUnsaved` écrit `hasUnsavedChanges` à chaque composition et retire l'entrée quand elle quitte la composition. Après l'enregistrement, `finished` rend `hasUnsavedChanges` faux avant même la fermeture de l'éditeur ; l'onglet ne consulte que l'entrée courante. Après une rotation, la table est remplie de nouveau par les écrans. Pas de cas où elle reste vraie à tort.
- **Dupliquer sans modifier** puis Accueil : pas de dialogue, par conception (copie non modifiée = simple consultation, ticket 027, comme la copie d'un générique) ; la pile Produits (éditeur de la copie) est gardée.
- **A. Clavier (piste la plus probable du constat)** : `adjustResize` + bord à bord ; la barre d'onglets n'est pas remontée au-dessus du clavier. Après « Dupliquer », on renomme la copie : le clavier ouvert couvre la barre et l'appui sur « Accueil » tombe sur le clavier.
- **B. Pile de l'onglet Accueil restaurée** (constaté en test) : `navigateToTab` restaurait la pile laissée dans l'onglet Accueil (`saveState`/`restoreState`). Un sous-écran de l'accueil ouvert avant de passer par Produits (Nouvelle séance, composition, « Tout voir »…) revenait au 1er appui sur Accueil ; il fallait un 2e appui pour l'accueil.
- **C. Fermeture de l'éditeur** : après enregistrement, `onExit = { navController.popBackStack() }` dépilait l'entrée du dessus, quelle qu'elle soit. Un enregistrement fini pendant la transition vers un autre onglet aurait pu dépiler l'écran arrivé (l'accueil) à la place de l'éditeur. Non provoqué en test.

## Décisions (30/11)
- **B** (choix du chef de projet, le porteur n'a pas de préférence) : depuis un autre onglet, un appui sur **Accueil ramène toujours à la racine de l'accueil** ; la pile de l'onglet Accueil n'est plus restaurée. Le dialogue « Quitter sans enregistrer ? » est conservé. Les autres onglets gardent leur comportement (pile gardée et restaurée).
- **A** (décision du porteur) : dans l'éditeur de produit, un appui hors d'un champ ferme le clavier ; il est aussi fermé à l'appui sur « Créer le produit » / « Enregistrer ». Généralisé aux autres formulaires (séance, profil…) par le composant commun `SubScreen`.
- **C** : ne fermer l'éditeur que s'il est encore l'écran affiché.

## Correction
- `ui/FuelApp.kt`, `openTab` : onglet Accueil ⇒ `popBackStack("home", inclusive = false, saveState = …)` (l'accueil, destination de départ, est toujours en bas de la pile), plus de `restoreState` pour l'accueil. La pile de l'onglet quitté est gardée, sauf modifications abandonnées (Continuer) ou si c'est la pile de l'accueil elle-même. Quitter l'onglet Accueil pour un autre onglet ne sauvegarde plus sa pile (elle ne serait jamais restaurée). Autres onglets : inchangés (`navigateToTab`).
- `ui/FuelApp.kt`, `NavController.popIfCurrent(entry)` : l'éditeur de produit se ferme seulement si son entrée est encore la courante (`currentBackStackEntry.id == entry.id`).
- `ui/components/DismissKeyboard.kt` (nouveau) : `rememberDismissKeyboard()` (masque le clavier, retire le focus) et `Modifier.onTapOutside` (appui non consommé par un champ, un bouton ou un élément cliquable).
- `ui/components/SubScreen.kt` : contenu de tous les sous-écrans avec `onTapOutside(dismissKeyboard)` ⇒ éditeur de produit, séance (nouvelle / modification), profil, ressenti, horaires, réglages.
- `feature/products/ProductsScreens.kt` : « Créer le produit » / « Enregistrer » ferment le clavier avant d'enregistrer (utile aussi quand l'enregistrement est refusé : les erreurs sont visibles).

## Tests
- `app/src/test/kotlin/app/fuel/ui/ProductDuplicateNavigationTest.kt` (13 tests, `MainScaffold` réel sous Robolectric, base du conteneur de l'appli neuve à chaque test ; aucun ViewModel hors écran ni base fermée par le test, règle BUG-036 sans objet) : Dupliquer → Créer le produit → Accueil ; Dupliquer sans modifier → Accueil (pas de dialogue, éditeur de la copie restauré par l'onglet Produits) ; Dupliquer et modifier → Accueil (dialogue, Annuler, Continuer) ; copie et original rouverts/refermés ; Accueil depuis l'éditeur de la copie ; Historique et Réglages ; Dupliquer et modifier → Historique ; 3 cas de rotation ; **Nouvelle séance → Produits → duplication → Accueil ⇒ accueil dès le 1er appui** ; Nouvelle séance → Produits → Accueil, puis Produits → Accueil ; « Créer le produit » puis Accueil aussitôt.
- `app/src/test/kotlin/app/fuel/ui/PopIfCurrentTest.kt` (3 tests) : éditeur au-dessus ⇒ fermé ; autre écran au-dessus ⇒ rien dépilé ; éditeur quitté pour la racine de l'accueil ⇒ l'accueil n'est pas dépilé.
- `app/src/test/kotlin/app/fuel/ui/components/DismissKeyboardTest.kt` (3 tests) : appui sur un texte ⇒ fermeture ; appui sur le champ ⇒ il garde le focus ; appui sur un bouton ⇒ clic reçu, pas de fermeture par le conteneur. Limite : sous Robolectric la vue n'est jamais en mode tactile et Compose redonne aussitôt le focus au premier champ après `clearFocus()` ; la fermeture effective du clavier se vérifie sur l'appareil.
- `FuelAppTest` (BUG-029) inchangé et vert.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.*"`.
- Sur l'appareil :
  1. Accueil → « Nouvelle séance » → onglet Produits → un produit personnel → Dupliquer → Créer le produit → **Accueil** ⇒ accueil dès le 1er appui.
  2. Produits → un produit → Dupliquer → renommer (clavier ouvert) → toucher une zone vide ou un texte du formulaire ⇒ le clavier se ferme, la barre d'onglets est visible ; toucher un autre champ ⇒ le clavier reste.
  3. Vider le nom → « Enregistrer » ⇒ clavier fermé, message d'erreur visible.
  4. Modifier un produit puis toucher Accueil ⇒ dialogue « Quitter sans enregistrer ? », Continuer ⇒ accueil.
  5. Produits → Dupliquer (sans modifier) → Accueil → Produits ⇒ l'éditeur de la copie est toujours là (les autres onglets gardent leur pile).
  6. Même chose dans « Nouvelle séance » et « Profil sportif » : toucher hors d'un champ ferme le clavier.

## Revue et QA (30/11/2026, branche intégrant develop @ bad9c04)

**Verdict : favorable.** Aucun défaut bloquant ; trois remarques mineures ci-dessous, sans fiche BUG.

### Revue
- `openTab` (`ui/FuelApp.kt:806-820`) : Accueil ⇒ `popBackStack("home", inclusive = false, saveState = …)`. L'accueil, destination de départ, est toujours en bas de la pile (la séance en cours `live/…` est empilée avec `popUpTo(home)` et n'a pas de barre d'onglets) : retour à la racine dans tous les cas, sous-écrans `home/...` compris (`home/record/{id}` du 045, Nouvelle séance, composition, horaires, « Tout voir »). L'écran « prêt » du 040 est la route `live/…`, sans barre : non concerné. Depuis un sous-écran de l'accueil, la pile n'est pas sauvegardée (`!inHomeTab`) ; depuis un autre onglet, elle l'est sauf « Continuer » (BUG-029 conservé). Autres onglets : `navigateToTab` inchangé, `saveState` faux en quittant l'accueil (pile jamais restaurée, rien ne s'accumule). Repli `navigate(home)` inatteignable en pratique, sans risque.
- `popIfCurrent` (`ui/FuelApp.kt:823-824`) : comparaison par `id` d'entrée, correcte ; utilisé aussi pour la flèche retour de l'éditeur (toujours courant à ce moment).
- `onTapOutside` (`ui/components/DismissKeyboard.kt:31`, `ui/components/SubScreen.kt:70`) : placé avant `verticalScroll`, donc parent du défilement et de tout le contenu ; les enfants traitent l'appui en premier (passe principale) ; `awaitFirstDown` exige un appui non consommé. Boutons, puces, lignes de choix, curseur, appui long, champs et défilement gardent leur geste (vérifié par tests). Tous les champs de saisie des onglets sont dans un `SubScreen` (le champ de nom de modèle du ravito est dans un dialogue, fenêtre à part).
- Aucune mention d'IA dans le diff ni dans les messages de commit.

### Remarques (mineures, non bloquantes)
1. **Glissé horizontal sur une zone vide = appui** (`DismissKeyboard.kt:31`) : `detectTapGestures` n'annule pas l'appui sur un déplacement non consommé ; un glissé horizontal commencé hors d'un contrôle ferme le clavier. Sans gravité (même effet qu'un appui hors champ) ; documenté par un test.
2. **Barre du bas des sous-écrans non couverte** (`SubScreen.kt:62`) : un appui sur une zone vide de `bottomBar` (ex. barre « Calculer ») ne ferme pas le clavier. Sans gravité.
3. **Éditeur non fermé si l'enregistrement finit après un changement d'onglet** (`FuelApp.kt:515`, `ProductsScreens.kt:311-316`) : voulu (piste C). La pile Produits, sauvegardée, ramène l'éditeur au retour dans l'onglet ; `finished` relance alors le `LaunchedEffect` : l'éditeur se ferme, avec un 2e toast « Produit créé ». Course de quelques millisecondes, non provoquée en test.

### QA — `spotlessCheck lint test assembleDebug` : OK, 844 tests, 0 échec (46 ignorés, déjà présents) — voir `docs/tests.md` §34
Tests ajoutés :
- `app/src/test/kotlin/app/fuel/ui/TabStackQaTest.kt` (5 tests, `MainScaffold`) : Historique → fiche → Accueil → Historique ⇒ fiche toujours là (deux fois de suite) ; fiche de l'accueil (`home/record`, 045) → Historique → Accueil ⇒ racine ; Réglages → Profil → Accueil → Réglages ⇒ profil restauré ; Accueil touché sur l'accueil ⇒ rien.
- `app/src/test/kotlin/app/fuel/ui/components/SubScreenDismissKeyboardQaTest.kt` (7 tests, vrai `SubScreen`, clavier remplacé par un compteur) : texte ⇒ fermé ; champ, bouton, puce, ligne de choix, appui long ⇒ gardé et geste reçu ; curseur RPE glissé (1 ↔ 10) et touché ⇒ valeur changée, clavier gardé ; défilement du formulaire ⇒ défile, clavier gardé ; glissé horizontal hors contrôle ⇒ fermé (remarque 1).

Non vérifié : essai sur appareil (S25) — fermeture effective du clavier, barre d'onglets visible ensuite, appuis avec gants ; sous Robolectric, un glissé commencé pile sur le bord d'un curseur placé dans le `SubScreen` tombe hors du curseur (artefact de coordonnées, identique sans BUG-055).
