# BUG-018 — Éditeur de produit : le champ en cours de saisie reste sous le clavier (API 28)

- **Statut** : corrigé (vérifié API 28) — 25/11/2026, ticket 012 ; vérifié par la qa sur `QA_API_28` (QA-FM16, ticket 013)
- **Gravité** : mineure (ergonomie ; contournement : fermer le clavier pour voir ce qu'on a tapé). Même famille que
  BUG-015.
- **Trouvé par** : qa, ticket 012 (25/11/2026)
- **Environnement** : émulateur `QA_API_28` (API 28), clavier numérique AOSP. Sur API 36 (`Medium_Phone_API_36.1`,
  Gboard) le champ « Ratio » n'est qu'à moitié visible au-dessus du clavier.

## Étapes
1. Produits > « Ajouter un produit », saisir un nom.
2. Toucher « Glucides (g) » (ou tout champ du bas : volume, sodium, caféine, ratio) et taper `25,25`.

## Attendu
Le champ défile au-dessus du clavier : on voit ce qu'on tape et l'erreur éventuelle.

## Obtenu
Le formulaire ne défile pas : le champ « Glucides » et sa valeur restent entièrement sous le clavier
(capture `docs/captures/qa-012-api28-champ-sous-clavier.png`). Clavier fermé, la valeur `25,25` est bien saisie.

## Analyse / piste
`SubScreen` (`app/.../ui/components/SubScreen.kt:42-65`) passe `contentWindowInsets = WindowInsets(0)` et la colonne
défilante n'applique aucune marge clavier : avec `enableEdgeToEdge()`, la zone ne rétrécit pas quand le clavier
s'ouvre, donc rien n'est à « ramener en vue ». Correction proposée : `Modifier.imePadding()` (ou
`windowInsetsPadding(WindowInsets.ime)`) sur la colonne défilante de `SubScreen` — profite aussi au profil
(ticket 009) et à la nouvelle séance (010) ; vérifier l'absence de double marge avec `consumeWindowInsets` de
`MainScaffold`, sur API 28 et API 36.

## Correction (developpeur, 25/11/2026)
`SubScreen` : la colonne défilante porte `consumeWindowInsets(padding).imePadding()`.
- Le contenu rétrécit au-dessus du clavier, et le champ qui a le focus défile en vue.
- `consumeWindowInsets(padding)` évite une double marge sur les écrans dont la barre du bas suit déjà le clavier (« Calculer », « Enregistrer la séance » du ticket 010).
- Profite aussi aux écrans Profil et Nouvelle séance.

Vérification :
- Sur `Medium_Phone_API_36.1`, avec Gboard : le champ Ratio, tout en bas, est entièrement visible au-dessus du clavier (`docs/captures/012-api36-ratio-au-dessus-clavier.png`).
- Nouvelle séance, champ Humidité : le bouton « Calculer » est collé au clavier, sans double marge (`012-api36-seance-clavier-sans-double-marge.png`).
- **Non vérifié par le développeur sur `QA_API_28`** : le lancement de cet émulateur (celui de la qa) a été refusé à mon poste. À revérifier par la qa. Sur API 28, `adjustResize` est déclaré (BUG-015), donc Compose reçoit les marges du clavier.
