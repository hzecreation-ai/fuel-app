# Ticket 067 — Séance en cours J (1/2) : chiffres, carte de la prochaine prise, actions

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 059
- **Réf.** : ticket 024 (Q6 : trois boutons retenus) ; `docs/design/024-j-specs.md` §1.2 (palette fixe), §1.3 (`displayChrono`, `displayCountdown`), §2 (`NextIntakeCard`), §3.9 ; planche 1 écran 5 ; tickets 015 (critères SEC-1 à SEC-12), 037, 040, 044 ; RAP-1, ENF-8, ENF-10
- **Parallélisme** : en même temps que 063 à 066, 069 à 079. 068 attend ce ticket (même fichier).

## Objectif
Habiller l'écran le plus critique sans rien changer à ce qui a été validé : fond noir, chrono géant, carte ambre de la prochaine prise, « Pris » citron ≥ 72 dp, « Terminer » par appui long, annulation 5 s.

## Périmètre
- `feature/live/LiveSessionScreen.kt`, `LiveSessionRoute.kt` : remplacement des **33 tailles en `sp`** et des couleurs en dur par `FuelTextStyles` (`displayChrono` 78 sp réduit jusqu'à 56, `displayCountdown` 70 sp réduit jusqu'à 48) et `LiveSessionPalette` ; `NextIntakeCard` (dans `feature/live/`) avec ses états `Waiting`, `Due` (contour clair 4 dp, compte négatif), `Paused`, `Done` et les badges de ce qu'on prend ; « Pris » en pilule citron, « Sauté » en carré arrondi à contour, écart 8 dp ; rangée « Pause », « Prises », « Terminer » (trois boutons de 56 dp, écart 8, « Terminer » par appui d'1 s) ; pause : pastille « En pause · 3:10 » jaune, chrono à 60 %, « Reprendre » citron ; rappels dégradés : bandeau corail en haut ; mode « prête » (040) : même style.
- Garde-fou 061 : retrait de l'exception `LiveSessionScreen.kt`.

## Hors périmètre
Frise ondulée et lignes « réalisé / cible » (068). Aucune modification de `LiveSessionViewModel`, `LiveSessionModel`, des rappels ni des notifications.

## Critères d'acceptation
- [ ] CA1 : chrono ≥ 64 sp et compte à rebours ≥ 56 sp sur 360 dp de large, sans toucher les bords (test Compose à 360 dp, 100 %).
- [ ] CA2 : « Pris » et « Sauté » ≥ 72 dp de haut, ne changent ni de taille ni de place à l'appui (test sur les bornes avant / après appui).
- [ ] CA3 : « Terminer » exige toujours un appui d'1 s ; l'annulation de 5 s reste (tests existants verts).
- [ ] CA4 : fond noir et palette fixe quel que soit le mode du téléphone ; contrastes de la palette fixe vérifiés (`ThemeContrastTest`).
- [ ] CA5 : aucune animation continue (pas d'animation infinie dans l'arbre : vérification par test ou relecture documentée) ; seule la seconde du chrono change.
- [ ] CA6 : états `Due`, pause, rappels dégradés et mode « prête » rendus conformes aux spécifications ; critères SEC-1 à SEC-12 du 015 toujours vérifiés.
- [ ] CA7 : aucune taille en `sp` ni couleur en dur dans `feature/live/` (garde-fou 061 sans exception pour ces fichiers).

## Tests existants impactés
`LiveSessionScreenTest`, `LiveReadyScreenTest`, `LiveDueCardScreenTest`, `LiveSessionUndoQaTest`, `LiveSessionBackgroundTest`, captures `LiveSessionCaptureTest`, `LiveDueCardCaptureTest` : textes et descriptions conservés.

## Captures et validation du porteur
- Captures avant / après (toujours sombre), 100 % et 200 % : en attente, prise due, pause, rappels dégradés, mode « prête » → `docs/captures/067-*.png`.
- Installation sur le S25 et **essai dehors** si possible (plein soleil, gants) ; accord du porteur noté ici avant le merge.
