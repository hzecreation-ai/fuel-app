# BUG-017 — Éditeur de produit : boisson sans volume, « Corrigez les champs signalés » sans champ signalé

- **Statut** : corrigé (25/11/2026, ticket 012)
- **Gravité** : mineure (ergonomie ; on comprend en relisant l'aide du champ Volume)
- **Trouvé par** : qa, ticket 012 (25/11/2026)
- **Environnement** : émulateur `Medium_Phone_API_36.1` (API 36), mode sombre ; même code sur API 28.

## Étapes
1. Produits > « Ajouter un produit ».
2. Nom « Iso QA », type **Boisson**, glucides `40`. Laisser le volume vide.

## Attendu
Le champ qui bloque l'enregistrement est signalé : le Volume est en rouge avec « Une boisson doit avoir un volume
supérieur à 0 mL. », et son libellé ne dit pas « facultatif » pour une boisson.

## Obtenu
- « Enregistrer » grisé et message rouge « Corrigez les champs signalés pour enregistrer. », mais **aucun champ n'est
  en rouge**.
- Le libellé du champ reste « Volume (mL) — facultatif » ; seule l'aide grise dit « Obligatoire pour une boisson… ».
- Même chose pour un nouveau produit sans nom ni glucides : le message rouge s'affiche dès l'ouverture alors que rien
  n'est signalé (choix volontaire de ne pas mettre en rouge un champ vide).

Capture : `docs/captures/qa-012-boisson-sans-volume.png`.

## Analyse / piste
`ProductsScreens.kt:422` : `showRequired = form.volumeText.isNotBlank()` masque `DRINK_VOLUME_REQUIRED` tant que le
champ est vide ; `ProductsScreens.kt:323` affiche `product_fix_errors` dès que `!form.isValid`.
Correction proposée (au choix) :
- afficher l'erreur des champs obligatoires vides après une première tentative d'enregistrement ou après la sortie du
  champ (état « touché »), et n'afficher `product_fix_errors` que dans ce cas ;
- ou remplacer `product_fix_errors` par un texte qui nomme ce qui manque (« Renseignez le nom, les glucides et, pour
  une boisson, le volume. ») ;
- libellé du volume selon le type : « Volume (mL) » pour une boisson, « Volume (mL) — facultatif » sinon.

## Correction (developpeur, 25/11/2026)
- Boisson : le libellé devient « Volume (mL) », sans « facultatif ».
- « Enregistrer » reste actif. Un appui avec une saisie incomplète met en rouge les champs en cause (nom, glucides, volume d'une boisson) et affiche « Corrigez les champs signalés en rouge pour enregistrer. ». À l'ouverture, rien n'est en rouge et le message n'apparaît pas.
- L'état « erreurs affichées » est conservé dans le `SavedStateHandle`.
- Tests : `ProductsScreenTest.a drink without volume flags the volume field after a save attempt` et `ProductsViewModelsTest.an invalid form is not saved`.
- Vérifié sur `Medium_Phone_API_36.1` (capture `docs/captures/012-boisson-sans-volume-signalee.png`).
