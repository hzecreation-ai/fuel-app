# BUG-146 — Clé Intervals.icu refusée : le bouton « Vérifier la clé » porte l'icône « Réessayer »

- **Statut** : corrigé au ticket 080 (02/12/2026), en revue (constaté en revue + QA du ticket 076, PR #95, 02/12/2026)
- **Gravité** : mineure (le mot est juste et l'action aussi ; seule l'icône trompe)
- **Lié à** : 064 (états de l'accueil, `UpcomingSection.kt`), 058 (kit, `ErrorBanner`), 076 (liste de Nouvelle séance), `024-j-specs.md` §1.2 (« un état = couleur + icône + mot »)

## Étapes
1. Intervals.icu connecté avec une clé refusée (401/403).
2. Accueil, « Tout voir » ou Nouvelle séance › « Choisir une séance Intervals.icu ».

## Attendu
Le bouton du bandeau, qui **ouvre Réglages › Intervals.icu**, montre une icône qui dit « aller régler » (engrenage des réglages `ic_tab_settings`, ou chevron), ou pas d'icône.

## Obtenu
« Vérifier la clé » porte la flèche circulaire `ic_kit_retry` : on croit que l'appui relance la requête (comme « Réessayer » du bandeau hors ligne, juste à côté dans le parcours), alors qu'il quitte l'écran pour les réglages. Capture : `docs/captures/076-erreur-cle-clair.png` / `-sombre.png` (worktree du 076).

Cause : `ErrorBanner` (kit, `StateMessages.kt`) met toujours `ic_kit_retry` sur son bouton ; `UpcomingStates` (`UpcomingSection.kt`) ne fait que changer le libellé (`retryLabel = upcoming_check_key`).

## Piste
Paramètre `actionIcon: Int? = R.drawable.ic_kit_retry` à `ErrorBanner` (ajouté en dernier, appels existants inchangés) ; `UpcomingSection.kt` passe l'engrenage (ou `null`) pour « Vérifier la clé ». Fichiers hors du périmètre du 076 (kit + accueil) : petit ticket, choix de l'icône par le designer / PO. Test : icône absente ou différente de `ic_kit_retry` sur le bandeau « clé refusée ».

## Correction (ticket 080, 02/12/2026)
- `ErrorBanner` (kit) : paramètre `actionIcon: Int? = R.drawable.ic_kit_retry`, ajouté en dernier (appels existants inchangés ; `null` = pas d'icône).
- `UpcomingSection.kt` : « Vérifier la clé » porte l'engrenage des réglages (`ic_tab_settings`, même dessin que l'onglet Réglages qu'il ouvre) ; « Réessayer » garde la flèche (`UpcomingError.actionIcon()`).
- Tests : `ClosureKitTest` (icône choisie par erreur ; le bouton dessine bien l'icône reçue, ou aucune).
