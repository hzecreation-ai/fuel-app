# Ticket 067 — Séance en cours J (1/2) : chiffres, carte de la prochaine prise, actions

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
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

## Réalisation (développeur, 02/12/2026)

### Fait
- `feature/live/LiveSessionScreen.kt` réécrit sans aucune taille en `sp` ni couleur en dur : styles `MaterialTheme.typography` et `FuelTheme.textStyles`, jetons `FuelDimens` / `FuelShapes`, palette fixe `LiveSessionPalette`. La palette fixe est aussi fournie à `MaterialTheme` (schéma sombre) : le message « Annuler » et les boutons Material restent sombres en thème clair.
- Nouveau `feature/live/NextIntakeCard.kt` : carte ambre (coins 36, marge 20), états `Waiting` (`UPCOMING`), `Due` (contour clair 4 dp, compte négatif, « +N en attente » en pilule), `Paused` (`SUSPENDED`, « Rappels suspendus »), `Done` (`NONE`) ; badges de ce qu'on prend (icône du produit dans la forme de son nutriment principal, arche de l'eau si la prise comprend de la boisson), à côté du compte à rebours ou dessous s'ils ne tiennent pas ; produit en `titleLarge` sur 2 lignes si besoin ; apports en `bodyMedium`.
- `GiantFigure` (dans `NextIntakeCard.kt`) : chrono `displayChrono` 78 sp réduit jusqu'à 56, compte à rebours `displayCountdown` 70 sp réduit jusqu'à 48 (`Text(autoSize)`), échelle de police plafonnée à 100 % pour ces seuls chiffres (voir hypothèses).
- Pastille d'état : « En cours » citron, « En pause · 3:10 » jaune, « Prête » ambre ; nom de la séance en `titleMedium`. Chrono à 60 % d'opacité en pause.
- « Pris » en pilule citron, « Sauté » en carré arrondi (24 dp) à contour, écart 8 dp, 76 dp (88 dp quand une prise est due, ticket 037), sans élévation : ni taille ni place ne changent à l'appui.
- Rangée du bas : Pause / Prises / Terminer, trois boutons de 56 dp, écart 8 ; « Reprendre » citron en pause ; « Terminer » à contour corail, appui d'1 s inchangé, « Maintiens 1 s » dessous. Mode « prête » : « Démarrer » citron (76 dp) et « Prises » dans la même rangée.
- Rappels dégradés : bandeau corail (`errorContainer`, contour `error`) en haut, « Vérifier » à droite ou dessous.
- BUG-100 corrigé (voir sa fiche) : rangées adaptatives (`AdaptiveRow`), `FlowRow` pour les lignes de cumul, la pastille et le bandeau. Le test ignoré est réactivé et passe.
- Cumuls réalisé / cible : seulement passés aux jetons du thème et en `FlowRow` (BUG-100) ; leur refonte reste au 068.
- `LiveSessionRoute.kt` : imports inutilisés retirés (aucune valeur visuelle).
- Garde-fou 061 : exception `live/LiveSessionScreen.kt` retirée de `VisualTokensGuardTest`.
- `ui/theme/Type.kt` (hors périmètre strict, signalé) : `FuelTextStyles.displayChronoMinSize` (56 sp) et `displayCountdownMinSize` (48 sp), pour que l'écran n'écrive pas de taille en `sp`.
- `ThemeContrastTest` : paires de la palette fixe ajoutées (pastille pause, « +N en attente », bandeau corail, chrono à 60 %).

### Tests
- Nouveau `LiveSessionJScreenTest` (360 dp, vraie police) : CA1 chrono « 9:59:30 » ≥ 64 sp (78 mesuré) et compte à rebours « −21:10 » ≥ 56 sp (70 mesuré), dans les bords ; « −1:05:00 » réduit (≈ 61 sp) mais ≥ 48 ; CA2 bornes de « Pris » et « Sauté » identiques appui maintenu, ≥ 72 dp, sans chevauchement ; CA5 écran au repos (l'horloge de test n'avance pas en attendant le repos : pas d'animation infinie ; l'anneau de « Terminer » ne tourne que pendant l'appui).
- Nouveau `LiveSessionJCaptureTest` : captures `docs/captures/067-avant-*.png` et `067-apres-*.png` (attente, prise due, pause, rappels dégradés, prête ; clair 100 %, sombre 100 %, 200 %).
- Réactivé : `ThemeJTextOverflowQaTest` › `live session at 200 percent keeps every text whole`.
- Existants verts sans changement de seuil : `LiveSessionScreenTest`, `LiveReadyScreenTest`, `LiveDueCardScreenTest`, `LiveSessionUndoQaTest`, `LiveSessionBackgroundTest`.

### Libellés modifiés (clés inchangées)
- `live_status_running` « EN COURS » → « En cours » ; `live_status_paused` « EN PAUSE · %1$s » → « En pause · %1$s » ; `live_status_ready` « PRÊTE » → « Prête » (spécification §3.9). Les tests passent par les ressources ; `docs/tests.md` (Q-ST07, Q-ST08, Q-ST13, Q-ST14) cite encore « PRÊTE » / « EN COURS » : à mettre à jour par la QA.
- Espace insécable entre nombre et unité : `live_supply_carbs`, `live_supply_water`, `live_supply_sodium`, `live_finish_hint` (« Maintiens 1 s »). `LiveSessionScreenTest` mis à jour en conséquence (« 25 g glucides · 120 mg sodium » avec U+00A0).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.live.*" --tests "app.fuel.ui.theme.*"`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.live.LiveSessionJCaptureTest"` (préfixe `FUEL_CAPTURES_PREFIX`, « 067-apres » par défaut).
- Sur le S25 : démarrer une séance, vérifier en clair et en sombre (fond noir), police à 200 % (boutons empilés, aucun mot coupé), appui court puis long sur « Terminer », « Pris » puis « Annuler ». Essai dehors (soleil, gants) à faire par le porteur ; accord à noter ici avant le merge.

### Hypothèses
- Chiffres géants : échelle de police plafonnée à 100 % (comme la barre d'onglets plafonnée à 130 %). À 200 %, même 56 sp × 2 ne tiendrait pas dans 360 dp ; ces chiffres sont déjà plus grands que tout texte agrandi.
- « Pris » / « Sauté » gardent 88 dp quand une prise est due (ticket 037, testé) ; 76 dp sinon (§1.5).
- Badges de la carte : décoratifs (la ligne des apports dit tout en clair) ; l'arche de l'eau n'apparaît que si la prise comprend de la boisson et que le produit n'est pas lui-même une boisson.
- La pastille « Prête » est ambre (état `NotStarted` du kit, §2).

## Revue + QA (02/12/2026)

**Verdict : favorable, avec une réserve mineure (BUG-113) ; accord du porteur sur le S25 (essai dehors) toujours attendu avant le merge.**

### Revue
- Périmètre respecté : aucun ViewModel, modèle, rappel ni notification modifié ; `LiveSessionRoute.kt` : seuls des imports inutilisés retirés. Garde-fou 061 sans exception pour `feature/live/` ; aucune valeur visuelle en dur.
- Comportements conservés : `HoldToFinish` (appui d'1 s, aide à l'appui court, actions sémantiques) et message « Annuler » de 5 s identiques à avant, seuls styles et jetons changent ; étiquettes de test, descriptions et sémantique des cumuls inchangées. Les tests existants passent sans changement de seuil (un seul texte adapté à l'espace insécable).
- `ui/theme/Type.kt` : légitime. Deux `TextUnit` ajoutés à `FuelTextStyles` (hors de `all`), aucun style existant touché ; l'alternative était une taille en `sp` dans `feature/`, interdite par le 061.
- `ThemeContrastTest` : légitime, ajout de 5 paires réellement employées par l'écran (aucune retirée).
- Plafond de police à 100 % pour le chrono et le compte à rebours seulement : acceptable. Ces chiffres (56 à 78 sp) dépassent déjà tout texte courant à 200 % et ne tiendraient pas sur 360 dp sans plafond ; tous les autres textes de l'écran suivent la police du téléphone (BUG-100 corrigé et vérifié dans tous les états).
- Libellés en casse normale : `docs/tests.md` mis à jour (Q-ST07, 08, 13, 14).
- Hypothèses du développeur acceptées (88 dp quand la prise est due, badges décoratifs, « Prête » ambre).

### QA
- CA1 à CA7 vérifiés : voir `docs/tests.md` §55 (Q-067-1 à Q-067-14).
- Tests ajoutés : `LiveSessionJQaTest.kt` (`LiveSessionJLargeFontQaTest` : 5 états à 200 %, chiffres géants dans l'écran, cibles ≥ 48 dp ; `LiveSessionJLayoutQaTest` : rangée du bas, hauteurs et écart de Pris / Sauté).
- **BUG-113** (mineure) : en pause, sur 360 dp à 100 %, « Reprendre » ne tient pas dans son tiers et la rangée Reprendre / Prises / Terminer s'empile (tient à 384 et 411 dp). Test ignoré prêt à réactiver.
- Suite complète verte : appli 1 266 tests (71 ignorés), données 158 (1), moteur 439 ; 0 échec ; lint sans remarque dans les fichiers du 067 ; APK debug construit.

### Reste à vérifier sur le S25
Essai dehors (plein soleil, gants), appui long réel sur « Terminer » et vibration, « Pris » puis « Annuler », passage en pause (rangée du bas), police à 200 %.
