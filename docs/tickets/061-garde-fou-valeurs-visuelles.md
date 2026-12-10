# Ticket 061 — Garde-fou automatique des valeurs visuelles en dur (P4)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA favorable (01/12/2026), branche `feature/061-garde-fou-valeurs-visuelles` (PR #72)
- **Taille** : S
- **Dépendances** : 057 (les jetons de texte doivent exister pour que la règle soit applicable)
- **Réf.** : ADR 009 (R1, J5, P4) ; modèle : `BackgroundScopeGuardTest` (ADR 007)
- **Parallélisme** : en même temps que 058, 059, 060 et 062 (un seul fichier de test).

## Objectif
Empêcher le retour de couleurs, tailles de texte et polices écrites en dur dans les écrans, et suivre l'avancement de la refonte : la liste des fichiers pas encore repris **se vide** ticket après ticket et doit être vide à la clôture (080).

## Périmètre
- Test JVM `VisualTokensGuardTest` (tests unitaires de `:app`) qui parcourt `app/src/main/kotlin/app/fuel/feature/` et échoue s'il trouve : `Color(0x`, `Color.Black`, `Color.White`, un nombre suivi de `.sp`, `FontFamily(`, ou une importation de `PaletteMaterialTheme`.
- Liste d'exceptions **par fichier**, avec le ticket qui doit la retirer (au départ : `ScheduleTimelineView.kt` → 070, `PlanPreview.kt`, `UpcomingSection.kt`, `UpcomingTiles.kt` → 063 / 064, `LiveSessionScreen.kt` → 067 ; à confirmer par un relevé au démarrage).
- Message d'échec clair : fichier, ligne, motif, et rappel de la règle R1.
- Section dans `docs/tests.md`.

## Critères d'acceptation
- [x] CA1 : un `Color(0xFF…)` ou un `16.sp` ajouté dans un fichier de `feature/` hors liste d'exceptions fait échouer le test, avec fichier et ligne (test du garde-fou sur un texte d'exemple).
- [x] CA2 : les commentaires et les chaînes ne déclenchent pas de faux positif (cas testés).
- [x] CA3 : une exception devenue inutile (fichier sans motif interdit) fait aussi échouer le test, pour que la liste se vide réellement.
- [x] CA4 : le test tourne dans la CI existante (`test`), en moins de 2 s.

## Tests existants impactés
Aucun.

## Captures et validation du porteur
Sans effet visible : pas de capture ni de validation sur le téléphone.

## Réalisation (developpeur, 01/12/2026)
- **Test** : `app/src/test/kotlin/app/fuel/ui/theme/VisualTokensGuardTest.kt` (tests unitaires de `:app`, donc dans la tâche `test` de la CI). Il parcourt `app/src/main/kotlin/app/fuel/feature/` et applique `VisualTokenRules` (objet du même fichier) au code seul : commentaires et contenu des chaînes sont effacés par `BackgroundScopeRules.codeOnly` (garde-fou 044, réutilisé tel quel, non modifié) ; le code des gabarits `${…}` reste vérifié.
- **Motifs interdits** : un nombre suivi de `.sp` (`16.sp`, `1.5.sp`, `20f.sp`), l'importation `androidx.compose.ui.unit.sp` (attrape aussi `taille.sp` sur une variable), `Color(0x`, `Color.Black`, `Color.White`, `FontFamily(`, toute mention de `PaletteMaterialTheme` (importation comprise).
- **Message d'échec** : une ligne par violation, `chemin/Fichier.kt:ligne : motif (raison)`, précédée du rappel de la règle R1 (où prendre couleurs, tailles et polices).
- **Liste d'exceptions** (par fichier, avec le ticket qui la retire), relevé fait au démarrage sur `develop` après 056 et 057 ; elle confirme la liste prévue :

| Fichier (`feature/…`) | Contenu relevé | Retrait |
|---|---|---|
| `fueling/ScheduleTimelineView.kt` | 4 × `.sp` + import | 070 |
| `home/PlanPreview.kt` | 2 × `.sp` + import | 063 |
| `home/UpcomingSection.kt` | import `sp` seul (inutilisé) | 064 |
| `home/UpcomingTiles.kt` | 4 × `.sp` + import | 064 |
| `live/LiveSessionScreen.kt` | 33 × `.sp` + import | 067 |

  Aucune couleur en dur, aucun `FontFamily(` ni `PaletteMaterialTheme` dans `feature/` (déjà nettoyés par 056 / 057).
- **CA3** : `every exception is still needed` échoue si un fichier de la liste n'a plus aucun motif interdit, ou s'il a été renommé ou supprimé.
- **Hors périmètre** : `docs/tests.md` non modifié (section à rédiger par la QA, consigne du chef de projet) ; aucun fichier de `main/` touché ; `HardcodedColorsGuardTest` (couleurs dans tout `app/`) inchangé et complémentaire. Les `dp` restent tolérés (R1) : le contrôle des marges, écarts et rayons via `FuelDimens` / `FuelShapes` n'est pas automatisé.

### Couverture des critères
| CA | Test |
|---|---|
| CA1 | `a hardcoded color or text size is reported with its file and line`, `sp unit import and PaletteMaterialTheme are reported` |
| CA2 | `comments, strings and allowed forms are not reported` (commentaires de ligne, KDoc, commentaires imbriqués, chaînes simples et brutes, caractère `'"'`, `16.dp`, `spacedBy`, `row1.spacing`, `Color.Unspecified`, `Color.Transparent`, `…typography.bodyLarge.fontFamily`), `code inside a string template is still checked` |
| CA3 | `every exception is still needed` |
| CA4 | classe complète en 0,23 s (rapport JUnit) ; tâche `testDebugUnitTest` déjà lancée par la CI |

### Comment tester
`./gradlew :app:testDebugUnitTest --tests "app.fuel.ui.theme.VisualTokensGuardTest"`. Vérification manuelle : ajouter `Text("x", fontSize = 16.sp)` dans un fichier de `feature/` hors liste (ex. `home/HomeScreen.kt`) → échec avec fichier et ligne ; retirer une ligne de la liste d'exceptions → échec ; vider tous les `.sp` d'un fichier listé sans retirer sa ligne → échec « exception devenue inutile ».

### Build
`./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : vert (`:app` : 1 107 tests, 0 échec, 62 ignorés).

## Revue + QA (01/12/2026)

**Verdict : favorable au merge.** Les quatre critères sont vérifiés ; un défaut mineur (BUG-102, motifs manquants) corrigé pendant la QA.

### Revue
- **Règles** : conformes à R1 / J5 (ADR 009) et à P4. `\b\d+(?:\.\d+)?[fF]?\s*\.\s*sp\b` ne prend pas `item1.sp` (pas de limite de mot entre `m` et `1`) ; l'importation `unit.sp` attrape `taille.sp` sur une variable, et l'importation joker `unit.*` est déjà refusée par ktlint : hypothèse « importation `sp` interdite » valable.
- **`PaletteMaterialTheme` partout** : le thème n'existe plus dans `main/` (056), toute mention dans `feature/` serait du code mort ou une erreur de compilation ; interdire le mot entier est sans risque de faux positif (commentaires et chaînes ignorés).
- **Réutilisation de `BackgroundScopeRules.codeOnly`** (test 044, paquet `app.fuel`) : couplage acceptable. La fonction est `internal`, générique, testée par son propre test (`code only keeps positions and lines`) et par les cas de 061 ; la dupliquer serait pire. À extraire dans un utilitaire de test commun si un troisième garde-fou s'en sert.
- **Exceptions** : 5 fichiers, relevé confirmé par le test lui-même (rien d'autre signalé, chaque exception encore utile). Tickets propriétaires cohérents avec l'ADR (063, 064, 067, 070). L'exception est par fichier entier : un autre motif ajouté dans un fichier listé n'est pas vu (les couleurs le sont par `HardcodedColorsGuardTest`) ; acceptable, la liste se vide.
- **Portée** : `feature/` seulement, comme demandé par P4 ; `ui/components` n'est pas couvert (kit 058 à 060 : jetons attendus, hors périmètre).
- **Lisibilité** : message d'échec clair (fichier, ligne, motif, raison, rappel R1). Rien à redire.

### QA
| CA | Vérification | Résultat |
|---|---|---|
| CA1 | Tests d'exemple + mutation réelle : `16.sp` et `Color(0xFF112233)` ajoutés à `home/HomeScreen.kt` → échec avec `home/HomeScreen.kt:645 : 16.sp`, `:646 : Color(0x` et l'importation ligne 3 | OK |
| CA2 | Commentaires (ligne, bloc, KDoc, imbriqués), chaînes simples et brutes, `\$` et `\"` échappés, caractères `'\''` / `'A'`, gabarits contenant des chaînes, identifiants proches (`spacing`, `whiteColor`, `fontFamilyName`) : aucun faux positif (`VisualTokensGuardQaTest`, 5 cas ajoutés) | OK |
| CA3 | Mutation : importation `sp` retirée d'`UpcomingSection.kt` → « exception devenue inutile : home/UpcomingSection.kt (ticket 064) » | OK |
| CA4 | Dans `:app:testDebugUnitTest` (CI `test`) ; 0,25 s + 0,06 s | OK |

- **BUG-102** (mineure, corrigé) : `TextUnit(16f, TextUnitType.Sp)`, `FontFamily.Monospace/Serif/SansSerif/Cursive` et `Color(0X…)` passaient. Trois motifs ajoutés à `VisualTokenRules`, cas dans `VisualTokensGuardQaTest`.
- Section `docs/tests.md` §50.
- **Build** : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : vert (appli 1 112 tests, 62 ignorés ; données 158, 1 ignoré ; moteur 439 ; 0 échec ; lint : 5 avertissements préexistants).
