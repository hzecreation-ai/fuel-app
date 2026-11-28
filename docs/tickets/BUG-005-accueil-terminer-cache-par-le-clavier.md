# BUG-005 — Accueil, étape 3 : « Terminer » est caché par le clavier

- **Statut** : corrigé (25/11/2026, corrections après revue du ticket 009)
- **Gravité** : mineure (ergonomie ; contournement : fermer le clavier)
- **Trouvé par** : qa, ticket 009 (vérification du point « premier appui sur Terminer ignoré »)
- **Environnement** : émulateurs `Medium_Phone_API_36.1` (API 36) et `QA_API_28` (API 28), clavier Gboard numérique

## Étapes
1. Accueil jusqu'à « Étape 3 sur 3 ».
2. Toucher le champ « FTP (W) » et saisir `230`.
3. Le clavier reste ouvert : chercher le bouton « Terminer ».

## Attendu
Le bouton « Terminer » (et « Retour ») reste visible au-dessus du clavier, ou la touche d'action du clavier du
dernier champ valide la saisie (« OK » / `ImeAction.Done`).

## Obtenu
- La barre de boutons de l'accueil reste sous le clavier (capture `docs/captures/qa-009-terminer-sous-clavier.png`) :
  il faut fermer le clavier pour la voir.
- Les deux champs ont `ImeAction.Next` : sur le champ « Poids », la touche ⇥ ne mène nulle part.
- Un appui à l'emplacement de « Terminer » **pendant** la fermeture du clavier atteint encore le clavier : à
  l'émulateur, l'appui envoyé juste après `KEYCODE_BACK` a frappé la touche ⇥ (« Suivant ») du clavier, déplacé le
  focus sur « Poids » et rouvert le clavier. C'est l'explication du « premier appui sur Terminer ignoré » noté par
  le développeur : ce n'est pas l'appli qui ignore l'appui.
- Clavier fermé et 1 s d'attente : le **premier** appui sur « Terminer » fonctionne à chaque essai (API 36 clair et
  sombre, API 28).

## Analyse / piste
`OnboardingContent` utilise un `Scaffold` dont la `bottomBar` n'applique que `navigationBarsPadding()` ; avec
`enableEdgeToEdge()`, il manque `imePadding()` (ou `WindowInsets.ime` dans les insets du Scaffold). Mettre
`ImeAction.Done` sur le dernier champ (fermeture du clavier). L'écran Profil des Réglages n'a pas ce défaut : sa
colonne défilante applique `imePadding()` et « Enregistrer » est dans le contenu défilant.

## Correction (developpeur, 25/11/2026)
La barre de boutons de l'accueil utilise `windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))` : elle reste au-dessus du clavier. Le dernier champ (poids) passe en `ImeAction.Done`, et `KeyboardActions(onDone = clearFocus)` ferme le clavier. Vérifié sur l'émulateur API 36 : clavier ouvert, « Terminer » visible, **un seul appui** suffit pour arriver aux onglets. Capture : `docs/captures/009-terminer-clavier.png`.
