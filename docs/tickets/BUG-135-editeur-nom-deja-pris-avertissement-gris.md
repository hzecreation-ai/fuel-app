# BUG-135 — Éditeur de produit : « Un produit porte déjà ce nom » ne se distingue plus de l'aide

- **Statut** : corrigé (développeur, 02/12/2026) — constaté en revue + QA du ticket 074 (PR #90) ; décision du chef de projet (délégation du porteur)
- **Gravité** : mineure (avertissement non bloquant, texte lisible ; aucune donnée en jeu)
- **Lié à** : ticket 027 (CA3), ticket 074 (hypothèse « nom déjà pris » de la fiche), `024-j-specs.md` §1.2 (« un état = couleur + icône + mot »)

## Étapes
1. Avoir un produit « Gel perso ».
2. « + » ⇒ Gel ⇒ taper « gel perso » dans Nom.

## Attendu
Le 027 (CA3) demande un **avertissement** sur le champ Nom ; avant le 074 il était en couleur d'erreur, sans mettre le champ en erreur. En J, un état se signale par couleur + icône + mot.

## Obtenu
Depuis le 074, la phrase « Un produit porte déjà ce nom. Tu peux enregistrer quand même. » remplace l'aide **dans le même gris** (`onSurfaceVariant`), sans icône ni couleur : à l'effort ou d'un coup d'œil, on la confond avec l'aide « 40 caractères au plus. ». Le développeur l'a noté en hypothèse (le kit n'a pas de variante « avertissement » de `FuelTextField`).

Vérifié par `ProductEditorQaTest` (« name already taken is a non blocking hint ») : le texte est là et le champ n'est pas en erreur ; seule la mise en valeur manque.

## Pistes
- Variante « avertissement » du message de champ dans le kit (`FieldMessage`) : icône d'info + couleur `belowTarget` (jaune « sous la cible », déjà utilisée pour les avertissements), sans état d'erreur ;
- ou un `InfoBlock` `Warning` sous le champ Nom.
Décision PO / designer, puis petit ticket kit + éditeur.

## Décision (chef de projet, délégation du porteur, 02/12/2026)
Avertissement non bloquant ⇒ style « attention » du kit : jaune « sous la cible » (`belowTarget`) + icône d'avertissement + le mot, sous le champ, sans contour d'erreur rouge et sans bloquer l'enregistrement.

## Correction (développeur, 02/12/2026)
- Kit (`FuelTextField.kt`) : paramètre `warning` de `FuelTextField` (ajouté en dernier, appels existants inchangés). Affiché à la place de l'aide, une erreur passe devant ; `FieldMessage` gagne une variante avertissement : icône `ic_kit_warning` (celle de l'`InfoBlock` `Warning`), décrite « Attention » (`kit_field_warning`), et phrase en `belowTarget` (contraste 15,0 en sombre, 6,8 en clair sur le fond). Ni contour ni état d'erreur dans la sémantique.
- Éditeur (`ProductsScreens.kt`) : « Un produit porte déjà ce nom. Tu peux enregistrer quand même. » passe par `warning` ; l'aide du nom revient quand le nom est libre.
- Test : `ProductEditorScreenTest` « BUG-135 … » — icône présente (étiquette `FuelTextFieldDefaults.WARNING_ICON_TAG`) et décrite « Attention », phrase en `belowTarget`, aide masquée, aucun nœud en erreur, « Enregistrer » appelé ; nom libre ⇒ aide revenue, plus d'icône. `ProductEditorQaTest` (non bloquant, champ pas en erreur) toujours vert.
