# Ticket 074 — Produits J (2/2) : éditeur de produit

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : M
- **Dépendances** : 073 (même fichier), 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.13 (éditeur) ; tickets 012, 029, 032, 035, 049, 052
- **Parallélisme** : en même temps que les autres écrans, sauf 073.

## Objectif
L'éditeur de produit avec les composants de J : type en choix groupé, champs habillés, aperçu de la pastille en tête, paire « Supprimer » + « Enregistrer ».

## Périmètre
- `ProductsScreens.kt` (partie éditeur et stock), `ProductIconPicker.kt` : `ChoiceGroup` du type ; `FuelTextField` / `FuelNumberField` (nom, valeurs par unité, stock) ; aperçu `ProductIconBadge` en tête ; grille d'icônes et choix de l'accent (citron par défaut, bleu canard, prune, ardoise — Q4) avec le kit ; dialogue d'ajout au stock ; paire « Supprimer » (`Danger`, si le produit existe, avec confirmation) + « Enregistrer » en `FloatingBottomAction`.

## Critères d'acceptation
- [ ] CA1 : erreur de borne sous le champ (contour + icône + phrase) ; « Enregistrer » indisponible tant que la saisie est invalide (règle actuelle).
- [ ] CA2 : le champ actif reste visible au-dessus du clavier et du bouton flottant.
- [ ] CA3 : l'aperçu reflète la forme du nutriment principal et l'accent choisis.
- [ ] CA4 : suppression avec confirmation ; modifications non enregistrées protégées au retour ; BUG-055 (enregistrement après changement d'écran) toujours couvert.
- [ ] CA5 : à 200 %, champs côte à côte empilés, aucun libellé tronqué.

## Tests existants impactés
`ProductFormTest`, `ProductFormByTypeTest`, `ProductFormIconTest`, `ProductQaTest` : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : création d'un gel, modification avec erreur, choix de l'icône → `docs/captures/074-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)
Branche `feature/074-produits-editeur` (partie de `integration/024-vague1`, qui contient le 073). Aucun ViewModel, moteur, donnée ni `FuelApp.kt` modifié ; la liste (073) n'est pas touchée ; aucun composant du kit modifié.

### Ce qui est fait
- `ProductsScreens.kt`, partie éditeur et stock :
  - **aperçu en tête** : `ProductIconBadge` 92 dp (56 au-delà de 130 % de police) à la forme du nutriment principal, avec l'icône et l'accent choisis, nom du nutriment écrit à côté (« Glucides », « Eau », « Sodium ») et phrase d'aide ; description « Aperçu de la pastille : Eau » (CA3) ;
  - **nom** en `FuelTextField`, **valeurs, stock et seuil** en `FuelNumberField` (erreur = contour corail + icône + phrase sous le champ, état d'erreur dans la sémantique, CA1) ;
  - **type** en `ChoiceGroup` plein (`Prominent`, comme le sport de la nouvelle séance) ; base d'une boisson (par contenant / par litre) en `ChoiceGroup` tonal ;
  - titres de section `SectionHeader` du kit ; « Modèle : … » et « Utilisé dans le plan de N séances » en `InfoBlock` ; « Corrige les champs… » et l'échec d'écriture en `ErrorBanner` (avec « Réessayer » pour l'échec) ;
  - **paire flottante** `ActionPair` dans `SubScreen(floatingAction)` : « Supprimer le produit » (`Danger`, produit existant seulement, confirmation) + « Enregistrer » / « Créer le produit » ; elle passe au-dessus du clavier et le contenu s'arrête au-dessus d'elle (CA2). « Dupliquer » devient un bouton tonal en fin de formulaire ;
  - boîtes de dialogue (abandon, suppression, rappel de stock 052, « + N ») avec `FuelButton` (suppression en `Danger`) ; le champ du « + N » en `FuelNumberField` ;
  - boutons −1 / +1 / + N en `FuelButton` tonals, groupe connecté (4 dp), descriptions inchangées ;
  - lint `ModifierParameter` sur `DecimalField` corrigé (`modifier` en premier paramètre facultatif) ;
  - confirmation au retour (BackHandler + flèche) et BUG-055 (clavier fermé à l'enregistrement) conservés.
- `ProductIconPicker.kt` : cases du kit (carte, choisie = conteneur tonal + contour 2 dp + coche) ; les pastilles de la grille reçoivent le **nutriment** de l'aperçu (paramètre `nutrient` du 059, règles du PO) ; les nuances d'accent sont dessinées dans la même forme. Accents (Q4) : **citron par défaut**, bleu canard, prune, ardoise.
- `ProductEditorModel.kt` (logique pure) : `previewNutrient(form)` (règles du PO du 059 appliquées à la saisie) et `errorRes(...)` (phrase d'erreur d'un champ, BUG-017).
- Textes : `res/values/strings_products_editor.xml` (aperçu).

### Libellés renommés
| Ressource | Avant | Après | Tests mis à jour |
|---|---|---|---|
| `product_accent_green` | « Vert » | « Citron » (Q4 : le vert a disparu de la palette J) | aucun test ne cherchait « Vert » ; `ProductEditorScreenTest` vérifie les quatre noms |

Aucun autre libellé changé. **Tests adaptés** (aucun retiré) : « Enregistrer », « Créer le produit » et « Supprimer le produit » sont dans l'action flottante, hors du défilement : `performScrollTo()` retiré devant ces trois boutons dans `ProductsScreenTest`, `ProductIconScreenTest`, `ProductIconQaTest`, `ProductStockReminderScreenTest`, `ProductStockReminderQaTest`, `ProductDuplicateNavigationTest`.

### Tests
- `ProductEditorModelTest` (JVM) : forme de l'aperçu pour chaque type, règle 3 aux bornes (4,9 g / 100 mg, 5 g, 99,9 mg), saisie illisible, hors bornes, négative ; phrase d'erreur selon le cas et `showRequired`.
- `ProductEditorScreenTest` (Robolectric, 360 dp, rendu natif) : CA3 (forme selon le type et la saisie, icône et accent choisis, citron par défaut), CA1 (erreur de borne : état d'erreur + phrase ; « Enregistrer » reste appuyable), CA2 (dernier champ amené à l'écran au-dessus de l'action flottante), CA4 (suppression = moitié `Danger` de la paire, ≥ 48 dp, avec confirmation ; pas de suppression à la création ; retour avec modifications ⇒ confirmation), CA5 (200 % : formulaire boisson en modification et gel avec erreur parcourus entièrement, aucun texte débordant, tronqué ou coupé dans un mot).
- Parcours avec ViewModel (enregistrement, BUG-017, BUG-055, copie, rappel de stock, stock 049) : tests existants verts.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.products.*" --tests "app.fuel.ui.ProductDuplicateNavigationTest"`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.products.ProductEditorCaptureTest"` → `docs/captures/074-{creation-gel,modif-erreur,icone}-{clair,sombre,clair-200,sombre-200}-{avant,apres}.png` (360 × 780 dp).
- Sur le S25 : « + » ⇒ type ⇒ éditeur ; changer le type et voir la forme de l'aperçu (gel fleur, boisson arche, pastille gemme ; « Autre » à 0 g / 200 mg ⇒ gemme) ; choisir icône et couleur ; saisir 600 g ⇒ erreur sous le champ ; champ du bas avec le clavier ouvert (visible au-dessus de « Enregistrer ») ; supprimer (confirmation) ; retour avec modifications ; police à 200 %.

### Hypothèses
- **« Enregistrer » reste disponible avec une saisie invalide** : c'est la règle actuelle (BUG-017) — l'appui signale les champs en cause et n'enregistre rien. Le désactiver empêcherait de montrer « Champ obligatoire » sur un formulaire vide et casserait les tests du 012 / 029. À confirmer par le PO si CA1 voulait dire autre chose.
- Unités : les libellés existants les contiennent déjà (« Glucides (g) ») et sont cherchés par les tests ; l'unité à droite du champ n'est donc pas utilisée (pas de doublon).
- « Un produit porte déjà ce nom » (027, non bloquant) : d'abord en gris (hypothèse), puis corrigé par BUG-135 : avertissement jaune + icône « Attention », sans état d'erreur.
- Paire flottante : « Supprimer le produit » passe sur deux lignes dans sa moitié à 100 % ; la paire s'empile à 200 %.
- Le message « Corrige les champs… » reste en fin de formulaire (près de l'action) ; les champs en cause sont signalés en place.
- Type en choix plein (`Prominent`) comme le sport ; base de la boisson en tonal.

## Accord du porteur
_À noter ici avant le merge (installation sur le S25)._

## Revue + QA (02/12/2026)
Une seule passe (revue de code et QA), tête `949c6ce` comparée à `origin/develop`. Détail : `docs/tests.md` §66.

**Verdict : favorable**, sous réserve de l'essai sur le S25 et de l'accord du porteur. Aucun défaut bloquant.

### Revue
- Périmètre respecté : `ProductsScreens.kt` (partie éditeur et stock), `ProductIconPicker.kt`, textes ; aucun ViewModel, moteur, donnée ni composant du kit modifié ; `ProductEditorModel` = logique pure ajoutée (R3), testée en JVM. Garde-fou 061 vert (plus aucun `.dp` dans l'éditeur).
- Kit utilisé sans doublon : `FuelTextField` / `FuelNumberField`, `ChoiceGroup`, `SectionHeader`, `InfoBlock`, `ErrorBanner` (avec « Réessayer »), `ActionPair` dans `SubScreen(floatingAction)`, `FuelButton` dans les dialogues.
- Comportements conservés : confirmation au retour (flèche et geste), confirmation de suppression (action en `Danger`, « Quitter » en texte, cohérent avec BUG-112), BUG-055 (clavier fermé à l'enregistrement, `save` partagé avec « Réessayer »), BUG-017, rappel de stock 052, stock 049, copie d'un modèle.
- Tests adaptés : retrait de `performScrollTo()` devant les boutons de la paire justifié (hors défilement) ; les vérifications qui suivaient sont gardées et plus strictes. Aucun test retiré.
- Hypothèses : « Enregistrer » toujours appuyable = règle du BUG-017, **conforme** ; le texte du CA1 (« indisponible tant que la saisie est invalide ») contredit sa propre parenthèse et est à corriger par le PO. Unités dans les libellés : d'accord. Nom déjà pris en gris : **BUG-135** (mineur, PO / designer).
- Captures relues : aperçu et formes justes (fleur, arche, gemme), citron vif seulement sur fond sombre (olive en clair), paire empilée à 200 %, aucun texte rogné.

### QA
- CA1 OK (bornes incluses, formats, nom trop long, rien en erreur à l'ouverture) ; CA2 OK en Robolectric à 100 % et à 200 % sur 780 dp, phrase d'erreur comprise (clavier réel à voir sur le S25) ; CA3 OK ; CA4 OK ; CA5 OK (clair et sombre, tous les états, dialogues compris).
- Tests QA ajoutés : `ProductEditorQaTest` (7), `ProductEditorDialogQaTest` (2).
- Bug : BUG-135 (mineur), **corrigé** le 02/12/2026 (avertissement jaune + icône « Attention » sous le champ Nom, sans erreur ni blocage ; variante `warning` de `FuelTextField`). Piège Robolectric du §59.1 élargi : dialogue à champ en `w360dp` bloqué même en rendu natif.

### À vérifier sur le S25
Clavier ouvert sur le seuil et sur le sodium d'une boisson (champ et erreur au-dessus de la paire), à 100 % et 200 % ; « + N » à 200 % ; aperçu et coche en plein soleil ; geste retour avec modifications.
