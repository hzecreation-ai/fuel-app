# BUG-055 — Onglet « Accueil » sans effet après la duplication d'un produit (non reproduit)

- **Statut** : en revue (branche `fix/BUG-055-accueil-apres-duplication`) — **non reproduit** ; signalé par le porteur sur le S25 (30/11/2026)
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
**Non reproduit** : les 12 tests de bout en bout ci-dessous passent sur develop sans modification du code de l'appli.

### Tests ajoutés (non-régression) — `app/src/test/kotlin/app/fuel/ui/ProductDuplicateNavigationTest.kt`
`MainScaffold` réel sous Robolectric, base du conteneur de l'appli (neuve à chaque test ; aucun ViewModel créé hors écran ni base fermée par le test, règle BUG-036 sans objet). Produit personnel « Gel maison BUG055 » créé avant chaque test.
1. Produits → produit → Dupliquer → Créer le produit → Accueil ⇒ accueil, sans dialogue (piste 1).
2. Dupliquer **sans modifier** → Accueil ⇒ accueil **directement** : une copie non modifiée est une simple consultation (règle du ticket 027, comme la copie d'un générique), donc pas de dialogue ; la pile Produits est gardée (l'éditeur de la copie revient avec l'onglet Produits), Produits retouché ⇒ liste, puis Accueil ⇒ accueil.
3. Dupliquer **puis modifier** → Accueil ⇒ dialogue ; Annuler garde l'éditeur ; Continuer ⇒ accueil, copie non enregistrée et non restaurée ensuite (piste 2).
4. Copie enregistrée, puis copie et original ouverts et refermés (flèche retour) → Accueil ⇒ accueil.
5. Copie enregistrée puis rouverte, Accueil depuis l'éditeur ⇒ accueil.
6. Après duplication : Historique, Réglages, puis Accueil ⇒ chaque écran s'affiche.
7. Dupliquer et modifier → Historique ⇒ dialogue, Continuer ⇒ historique, puis Accueil ⇒ accueil.
8. Rotation après Dupliquer, puis enregistrement et Accueil ⇒ accueil.
9. Rotation après Dupliquer et modification ⇒ Accueil demande toujours confirmation, Continuer ⇒ accueil.
10. Rotation une fois la copie enregistrée ⇒ Accueil ⇒ accueil.
11. Sous-écran de l'accueil (« Nouvelle séance ») laissé pour l'onglet Produits, duplication enregistrée ⇒ 1er appui sur Accueil : le sous-écran laissé est rouvert ; 2e appui : accueil (voir piste B).
12. « Créer le produit » puis « Accueil » aussitôt (horloge Compose arrêtée) ⇒ Accueil marche ensuite, la copie est dans la liste (voir piste C).

### Lecture du code (`ui/FuelApp.kt`, `feature/products/`)
- **Marqueur `unsaved` (piste 3)** : `TrackUnsaved` écrit `hasUnsavedChanges` à chaque composition et retire l'entrée quand elle quitte la composition. Après l'enregistrement, `finished` rend `hasUnsavedChanges` faux avant même la fermeture de l'éditeur ; l'onglet ne consulte que l'entrée **courante** (`currentBackStackEntry.id`) : une valeur restée sur une autre entrée est sans effet. Après une rotation, la table est recréée puis remplie de nouveau par les écrans. Pas de cas où elle reste vraie à tort.
- **`saveState` / `restoreState` / `launchSingleTop`** : l'onglet n'est sans effet que si l'on est déjà à la racine de cet onglet (`launchSingleTop`, voulu). Depuis un sous-écran de l'onglet courant, `openTab` revient à sa racine (BUG-029). Depuis un autre onglet, `navigateToTab` **restaure la pile laissée dans l'onglet visé** (voir piste B).
- **Dialogue** : `pendingTab` est sauvegardé (`rememberSaveable`) ; Annuler/Continuer le referment toujours.

### Pistes restantes pour le constat du porteur
- **A. Clavier (la plus probable)** : `adjustResize` + bord à bord ; la barre d'onglets n'est pas remontée au-dessus du clavier (`consumeWindowInsets` sur le contenu seulement). Après « Dupliquer », le porteur renomme en général la copie : le clavier ouvert couvre la barre, l'appui sur « Accueil » tombe sur le clavier et « ne fait rien ». Rien à corriger dans la navigation ; une amélioration possible (à arbitrer par le PO/designer) serait de fermer le clavier quand on touche hors d'un champ, ou après « Créer le produit ».
- **B. Pile de l'onglet Accueil restaurée** : comportement voulu par `navigateToTab` (chaque onglet garde sa pile). Si un sous-écran de l'accueil était ouvert avant de passer par Produits (séance, composition, « Tout voir »…), le premier appui sur Accueil le rouvre au lieu de la racine ; un second appui ramène à l'accueil (test 11). Le porteur peut l'avoir perçu comme « Accueil ne ramène pas à l'accueil ». À trancher par le PO si l'onglet Accueil doit toujours ramener à sa racine (changement de comportement, hors de ce ticket).
- **C. Enregistrement fini pendant la transition** (lecture seule, non reproduit) : la fermeture de l'éditeur après enregistrement (`ProductEditorRoute`, `onExit = { navController.popBackStack() }`) dépile **l'entrée du dessus**, quelle qu'elle soit. Si l'écriture se terminait alors que l'éditeur, déjà quitté par l'onglet Accueil, était encore composé (transition), l'accueil pourrait être dépilé à sa place. Le test 12 ne le provoque pas (moment exact de fin d'écriture non maîtrisé sous Robolectric). Durcissement possible, si le cas réapparaît : ne dépiler que si l'entrée de l'éditeur est encore la courante.

## Correction
Aucune modification du code de l'appli (non reproduit). Tests conservés comme non-régression.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.ProductDuplicateNavigationTest"` (12 tests).
- Sur l'appareil : Produits → un produit personnel → Dupliquer → renommer → **fermer le clavier** → Créer le produit → Accueil ⇒ accueil. Refaire sans fermer le clavier : l'appui sur la zone de la barre tombe sur le clavier (piste A).
