# Ticket 114 — Icône définitive de Kerozen dans l'appli

- **Statut** : revue et QA vertes (08/12/2026), prêt pour la PR ; réalisation (développeur, 08/12/2026) — décision du porteur (08/12/2026) : il valide l'icône « fleur citron » proposée par le designer pour la fiche Play Store
- **Taille** : S
- **Agent** : developpeur (avis du designer UX sur les rendus)
- **Dépendances** : 021 (publication), BUG-098 (écran de démarrage, corrigé)

## Besoin
L'icône de l'appli est encore la goutte blanche provisoire sur fond bleu `#00658E` (`ic_launcher_foreground.xml`, « à remplacer avec le nom définitif »). Google demande que l'icône de la fiche Play Store corresponde à celle de l'appli installée. Le porteur a validé l'icône du designer : fleur citron `#C8F03C` à 8 lobes, anneau encre, cœur ambre `#FFB870`, sur fond encre `#0A0C0F` (`docs/design/store-icone.svg`, 512 × 512).

## Critères d'acceptation
- [x] CA1 : icône adaptative (`mipmap-anydpi/ic_launcher.xml`) : fond encre `#0A0C0F`, premier plan = la fleur, l'anneau et le cœur de `store-icone.svg`, en vecteur, dans la zone sûre de 66 dp sur 108 dp (rien de coupé en rond, en carré arrondi, en goutte).
- [x] CA2 : icône monochrome (icônes thématiques d'Android 13+) : silhouette lisible de la fleur et de l'anneau, sans le cœur si besoin.
- [x] CA3 : icône ronde et icônes de repli pour les anciennes versions d'Android si le projet en déclare (minSdk du projet) ; aucune trace de la goutte provisoire ni du bleu `#00658E` dans `res`.
- [x] CA4 : écran de démarrage (SplashScreen) cohérent avec la nouvelle icône, en clair et en sombre ; BUG-098 reste corrigé (aucune couleur hors palette J).
- [x] CA5 : la version debug « Kerozen dev » reste distinguable de la version publiée sur le téléphone (par exemple un petit marqueur sur l'icône debug, ou une teinte), proposition du designer.
- [x] CA6 : les couleurs viennent de la palette J (pas de couleur en dur hors `ui/theme` ou ressources de couleur prévues) ; garde-fous existants verts (`HardcodedColorsGuardTest` ou équivalent).
- [x] CA7 : rendus PNG de l'icône (lanceur rond et carré, monochrome, démarrage clair et sombre) dans `docs/design/rendus/` pour l'avis du designer et du porteur ; essai sur le S25. (Rendus faits : `docs/design/rendus/114-icone-controle.png` ; essai S25 fait par le porteur le 08/12.)
- [x] CA8 : suite complète verte ; build release (R8) vert.

## Hors périmètre
Visuels de la fiche Play Store (fiche 021 et `docs/design/store-*`).

## Réalisation (développeur, 08/12/2026)
- **Premier plan** `drawable/ic_launcher_foreground.xml` : tracé de la fleur de `store-icone.svg` repris tel quel (repère −50…+50), mis à l'échelle comme sur la fiche Play Store (512 px = les 72 dp visibles, facteur 0,50625) : fleur de rayon 25,3 dp, dans la zone sûre de 33 dp (rien de coupé en rond, carré arrondi, squircle, goutte). L'anneau est un trou (`fillType="evenOdd"`) qui laisse voir le fond, comme l'anneau couleur du fond du SVG ; cœur ambre par-dessus.
- **Couleurs** : nouvelle ressource `values/colors_launcher.xml` (`launcher_background` `#0A0C0F`, `launcher_flower` `#C8F03C`, `launcher_heart` `#FFB870`, palette J sombre) ; les vecteurs y font référence, aucune couleur en dur dans les drawables de l'icône.
- **Fond** `drawable/ic_launcher_background.xml` : aplat `@color/launcher_background` (le bleu `#00658E` a disparu).
- **Monochrome** `drawable/ic_launcher_monochrome.xml` : même silhouette (fleur percée de l'anneau + cœur plein), déclarée dans `mipmap-anydpi/ic_launcher.xml`. Le cœur est gardé : il reste lisible jusqu'à 24 px.
- **Icône ronde / repli** : minSdk 28, l'icône adaptative sert partout ; le manifeste pointe déjà `roundIcon` vers `@mipmap/ic_launcher`. Aucune icône bitmap de repli à produire.
- **Écran de démarrage** : inchangé dans sa structure (fond `splash_background` `#0A0C0F` en clair et en sombre, BUG-098) ; son icône est le nouveau premier plan, donc la fleur citron sur encre. Commentaire de `themes.xml` mis à jour.
- **Version debug** (CA5) : `app/src/debug/res/values/colors_launcher.xml` remplace seulement `launcher_background` par le brun ambré `#3A2410` (`tertiaryContainer` sombre de J). Même fleur, fond chaud au lieu de l'encre : sobre, dans la palette, distinguable à côté de la version Play. L'écran de démarrage debug reste sur encre. En icônes thématiques (monochrome), les deux versions sont identiques ; le nom « Kerozen dev » les distingue.
- **Hors périmètre strict, signalé** : l'icône de notification `drawable/ic_stat_fuel.xml` était aussi la goutte provisoire ; remplacée par la silhouette de la fleur (mêmes tracés, rayon 10 dp sur 24), pour respecter « aucune trace de la goutte provisoire ».
- **Garde-fou** : `app/src/test/kotlin/app/fuel/ui/theme/LauncherIconGuardTest.kt` (5 tests) : plus de `#00658E` / `#00344C` dans `res` (main et debug), couleurs de l'icône = palette J, couches fond / premier plan / monochrome déclarées, fleur dans la zone sûre, fond debug distinct. `HardcodedColorsGuardTest` reste vert.
- **Rendu de contrôle** : `docs/design/114-icone-controle.svg` (généré à partir des tracés du vecteur) → `docs/design/rendus/114-icone-controle.png` : masques rond, carré arrondi, squircle, goutte (publiée et debug), calque 108 dp avec zones 72 / 66 dp, petites tailles 48 / 36 / 24 px, monochrome sous trois teintes, écran de démarrage clair / sombre / debug, et `store-icone.svg` en référence. Le projet n'a pas de test de capture Robolectric : vérification de l'APK par `aapt2 dump resources` (debug : fond `#3A2410` ; release : `#0A0C0F` ; démarrage `#0A0C0F`).

### Comment tester
1. `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` puis `INTERVALS_CLIENT_ID=… ./gradlew :app:assembleRelease` : verts.
2. Sur le S25 : installer debug et release ; vérifier l'icône dans le lanceur (fleur citron, cœur ambre, rien de coupé), la différence de fond debug / publiée, les icônes thématiques (Paramètres > Fond d'écran et style > Icônes de l'appli), l'écran de démarrage à froid en clair puis en sombre, et l'icône d'une notification de rappel.

## Essai du porteur sur le S25 (08/12/2026)
Kerozen (release signée clé debug) et Kerozen dev installés : « c'est bon pour l'icône, ok pour le fond brun » (version debug sur fond `#3A2410`).

## Revue et QA (08/12/2026)
**Verdict : vert.** Détail : `docs/tests.md` § 122.
- Premier plan fidèle à `store-icone.svg` (même tracé, anneau 21,11 et cœur 11,11 = 76 et 40 ÷ 3,6, échelle 0,50625) ; fleur de rayon 25,3 dp dans la zone sûre de 33 dp ; aucun masque ne la coupe.
- Monochrome : couche dédiée, blanche, même silhouette. `ic_stat_fuel.xml` : silhouette blanche sur transparent, 20 dp dans 24 dp, lint sans alerte.
- Couleurs palette J (`colors_launcher.xml` main et debug), vérifiées dans les APK (`aapt2`) : debug `#3A2410`, release `#0A0C0F` ; démarrage `#0A0C0F` en clair et en sombre (BUG-098 toujours corrigé).
- Plus de `#00658E` / `#00344C` ni de goutte provisoire dans `res` (main et debug).
- `LauncherIconGuardTest` : rouge si le fond repasse à `#00658E` (contre-épreuve), vert une fois restauré.
- Suite : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :app:assembleDebug` verte (2 291 tests app, 0 échec) ; `assembleRelease` (R8) vert.
- Remarques non bloquantes : icônes thématiques et icône de notification non citées dans l'essai S25 du porteur ; garde-fou de zone sûre limité au premier plan.
