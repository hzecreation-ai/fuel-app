# Ticket 020 — Finitions : accessibilité, performance, batterie

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — développé le 01/12/2026 (branche `feature/020-finitions`)
- **Taille** : M
- **Dépendances** : 015 à 019
- **Réf.** : architecture §11

## User stories / exigences couvertes
ENF-2, ENF-8, ENF-9, ENF-10, ENF-11.

## Critères d'acceptation
- [ ] ENF-9 : démarrage à froid ≤ 2 s sur S25 Ultra et sur un émulateur milieu de gamme (Baseline Profile si nécessaire) ; recalcul des jauges ≤ 100 ms.
- [ ] ENF-10 : cibles ≥ 48 dp, contraste WCAG AA (Accessibility Scanner), mode sombre complet.
- [ ] ENF-11 : tous les éléments interactifs libellés (TalkBack testé sur les parcours clés).
- [ ] ENF-2 : parcours complet en mode avion (calcul → ravito → échéancier → séance → historique → export).
- [ ] ENF-8 : mesure finale de batterie sur 6 h jointe.


## Note du ticket 011 (25/11/2026, revue R10)
- OkHttp est **forcé en 5.4.0** (`strictly`) sous Ktor 3.6.1, qui est compilé contre OkHttp 5.5.1 : OkHttp 5.5 exige compileSdk 37. Seul le GET Open-Meteo est vérifié ; il y a un risque de `NoSuchMethodError` sur un chemin non exercé.
- **À chaque montée de Ktor ou d'OkHttp, rejouer un appel réel** : « Récupérer la météo » sur émulateur, et l'appel Intervals.icu du ticket 018.
- Retirer `strictly` au passage à compileSdk 37.

### Décision du porteur (28/11/2026)
Accessibilité ramenée au **niveau minimal** (libellés pour les tests, cibles ≥ 48 dp, contrastes AA). Les vérifications TalkBack / Accessibility Scanner de ce ticket sont **retirées** du périmètre.

## Réalisation (développeur, 01/12/2026)

Périmètre confié : ENF-9 (recalcul des jauges, préparation de la mesure du démarrage à froid), ENF-10 / ENF-11 au niveau minimal (audit automatique, corrections), ENF-2 (parcours sans réseau). Mesure de batterie (ENF-8), essai réel en mode avion et mesure du démarrage sur le S25 : réservés au porteur (protocoles plus bas). Versions d'OkHttp et de Ktor inchangées.

### ENF-9 — Performance
- **Recalcul des jauges** : deux tests de mesure, qui échouent au-delà de 100 ms.
  - Moteur seul (`GaugeRecalculationPerformanceTest`, `:engine`) : séance de 8 h à 90 g/h avec hydratation (3 jauges), plan de **40 lignes**. 200 essais après échauffement : **médiane 0,02 ms, 95e centile 0,08 ms, pire 0,6 ms**. La médiane doit rester ≤ 10 ms : on garde 10 fois de marge pour un téléphone plus lent qu'un PC. « Proposer un plan » avec 40 favoris, l'opération la plus lourde de l'écran Ravito : **médiane 9 ms, pire 14 ms**.
  - Bout en bout côté écran (`FuelingRecalculationPerformanceTest`, vrai `FuelingViewModel` sur Room) : un « + » ou un « − » enchaîne la nouvelle liste, la sauvegarde de l'état en JSON, le recalcul des 3 jauges et la publication de l'état. Plan de 12 lignes, séance de 6 h : **médiane 0,1 ms, 95e centile 0,2 ms, pire 0,6 ms**.
  - Ces chiffres viennent d'un PC sous JVM. Sur téléphone, il faut compter 10 à 30 fois plus : on reste très loin des 100 ms.
- **Démarrage à froid** : la mesure se prépare avec le script `scripts/cold-start.sh` (voir le protocole ci-dessous). Le porteur la fera sur le S25.
- **Baseline Profile : non ajouté.** Raisons :
  1. L'APK release embarque **déjà** un profil de démarrage. `assembleRelease` contient `assets/dexopt/baseline.prof` (13,6 Ko), fusionné par AGP à partir des profils fournis par Compose, Material 3, Navigation, etc. `androidx.profileinstaller` 1.4.0 est déjà présent par dépendance transitive ; il installe ce profil, y compris sur un APK installé à la main.
  2. Un profil propre à l'appli demande un module `:baselineprofile` (plugin `androidx.baselineprofile`, Macrobenchmark, UiAutomator) **et un appareil ou émulateur pour le générer**. En CI, il faudrait un émulateur géré par Gradle (accélération KVM, plusieurs minutes, source d'instabilité). Il faudrait aussi vérifier la compatibilité avec AGP 9.5 et compileSdk 36, déjà contraint (voir `libs.versions.toml`). Ce n'est ni simple ni sans risque pour la CI.
  3. Il ne servira que si la mesure dépasse 2 s. Dans ce cas : ouvrir un ticket dédié et générer le profil sur le poste du développeur, pas en CI.

### ENF-10 / ENF-11 — Accessibilité minimale (pas de TalkBack)
- **Audit automatique des écrans** (`testing/AccessibilityAudit.kt`, utilisé par `ui/AccessibilityAuditTest`) : il parcourt l'arbre sémantique de toutes les fenêtres affichées (écran, dialogues, menus) et vérifie trois règles :
  - tout élément actionnable (appui, appui long, curseur) a un **libellé**, texte ou description ;
  - il mesure au moins **48 × 48 dp** ;
  - toute image annoncée a une description.

  La cible retenue est la **taille de mise en page** de l'élément, qui inclut la marge minimale de 48 dp de Material 3. Exemple : un bouton icône de 40 dp occupe 48 dp. On n'utilise pas la zone tactile `touchBoundsInRoot` : Compose l'étend à 48 dp pour tout élément cliquable, même de 24 dp, et l'audit ne trouverait alors plus rien. `AccessibilityAuditRulesTest` vérifie que l'audit détecte bien un bouton sans libellé et une cible de 24 dp.
- **Écrans audités, en thème clair puis sombre**, dans l'appli réelle (`MainScaffold`, données d'exemple) : Accueil, Nouvelle séance, Ravito, Horaires, Séance prête, Séance en cours, Historique, Fiche de séance, Ressenti, Produits, Choix du type, Éditeur de produit, Réglages, Profil, Rappels et batterie, Montre, Intervals.icu, Mes données, Comment c'est calculé, À propos. Au premier lancement, on audite aussi l'avertissement santé et le premier écran du profil. **Résultat : 0 écart.** Rien à corriger dans les écrans.
- **Contrastes AA** (`ui/theme/ThemeContrastTest`) : **202 paires** de couleurs réellement utilisées, en clair et en sombre. Le seuil est 4,5:1 pour un texte et 3:1 pour un pictogramme ou une barre. Les paires viennent de trois sources :
  - le schéma Material 3 provisoire (textes des composants sur leurs fonds, boutons, erreurs, Snackbar, bordures de champ) ;
  - la palette validée et son pont `PaletteMaterialTheme` (états de jauge, pastilles, icônes, bandeau d'erreur Intervals.icu) ;
  - la palette toujours sombre de la séance en cours.

  Le calcul WCAG (`testing/WcagContrast.kt`) est vérifié sur des valeurs de référence : noir sur blanc = 21:1, #767676 sur blanc = 4,54:1.
- **Seule correction** : dans le **profil d'une séance à venir** (tuiles Intervals.icu de l'accueil, `UpcomingTiles.kt`), le vert clair des barres des zones 1-2 n'avait que **2,1:1** sur le fond clair, pour 3:1 demandé. Son opacité passe de 45 % à **70 %**, soit 3,4:1. Effet visible léger : ces barres sont un peu plus foncées en thème clair. Le sombre ne change presque pas. On n'a pas touché aux deux palettes (P1 de l'ADR 009 reporté).
- **Mode sombre complet** (`ui/theme/HardcodedColorsGuardTest`, garde-fou permanent) : aucune couleur en dur dans les écrans, aucune mise en page XML, aucun pictogramme à couleur fixe. Sont exclus de cette dernière règle l'icône de l'appli, celle des notifications et le logo Intervals.icu. Il reste **2 exceptions connues**, toutes deux sombres et sur l'écran Séance en cours, toujours noir : `Color.Black` (fond, `FuelApp.kt`) et `Color(0xFF7DD99A)` (état « OK », `LiveSessionScreen.kt`). Elles valent exactement `LiveSessionPalette.background` / `.inTarget` et seront remplacées au chantier P1 de l'ADR 009. Les thèmes de fenêtre XML ont déjà une variante `values-night`.

### ENF-2 — Hors ligne
- **Test de bout en bout sans réseau** (`OfflineJourneyTest`) : vrais écrans, ViewModels, base Room, moteur, contrôleur de séance (alarmes) et export. Les vrais clients Open-Meteo et Intervals.icu (Ktor) sont branchés sur un moteur HTTP qui lève `UnknownHostException`, comme en mode avion. Une clé Intervals.icu et la position sont accordées : l'appli **tente** vraiment les deux appels (le test le vérifie).
  1. **Calcul** : la liste Intervals.icu affiche « Hors ligne — impossible de charger les séances. » avec « Réessayer », et « Récupérer la météo » affiche « Pas de connexion : saisis la température à la main. ». Ensuite saisie, calcul et enregistrement de la séance.
  2. **Ravito** : « Proposer un plan » depuis un favori, jauges calculées, plan enregistré.
  3. **Horaires** : générés et enregistrés.
  4. **Séance** : démarrage (rappels locaux), une prise « Pris », fin de séance (statut « terminée »).
  5. **Historique** : la séance apparaît, « Ressenti à noter ».
  6. **Export** : fichier JSON écrit, avec le produit, la prise « Pris » et la séance terminée.

  Aucune erreur de fond, aucun plantage.

### Fichiers
- Code de production : `app/src/main/kotlin/app/fuel/feature/home/UpcomingTiles.kt` (opacité des barres zones 1-2).
- Nouveaux tests :
  - `engine/src/test/kotlin/app/fuel/engine/composition/GaugeRecalculationPerformanceTest.kt` ;
  - dans `app/src/test/kotlin/app/fuel/` : `feature/fueling/FuelingRecalculationPerformanceTest.kt`, `ui/AccessibilityAuditTest.kt`, `ui/theme/ThemeContrastTest.kt`, `ui/theme/HardcodedColorsGuardTest.kt`, `OfflineJourneyTest.kt` ;
  - outils de test : `testing/AccessibilityAudit.kt`, `testing/AccessibilityAuditRulesTest.kt`, `testing/WcagContrast.kt`.
- Outil : `scripts/cold-start.sh` (mesure du démarrage à froid).

### Points pour le porteur
1. **Mesure du démarrage à froid sur le S25** : à faire avec le protocole ci-dessous, puis noter le résultat ici. Si le temps dépasse 2 s, ouvrir un ticket « Baseline Profile propre à l'appli ».
2. **Barres « zones 1-2 » plus foncées** dans le profil des séances à venir (thème clair) : seul changement visible du ticket. À valider à l'œil.
3. **Barre neutre** du même profil, quand l'intensité est inconnue (`onSurfaceVariant` à 35 %) : environ 1,6:1 en thème clair (estimation), non corrigée et non incluse dans le test. Elle ne porte pas d'intensité et sert de repère de durée. À trancher : la laisser ainsi, ou lui appliquer la même correction qu'aux zones 1-2.
4. **Flèche retour et boutons « + / − » du Ravito** : 40 dp visibles, 48 dp de mise en page et de zone tactile (marge Material 3). Ils passent l'audit. Pour des boutons de **48 dp visibles** (gants), ce serait une décision de design (ticket 024).
5. Couverture de l'audit : ne sont pas parcourus les dialogues de confirmation, le menu « Ajouter » de l'accueil (masqué tant que « Nouvelle séance » est visible ; sa cible de 48 dp est vérifiée par `HomeAddButtonTest`) ni le planning de la semaine. Ils utilisent les mêmes composants Material.

## Protocoles des essais réservés au porteur

### Démarrage à froid (ENF-9, ≤ 2 s)
1. Construire un APK **release** : une version debug est bien plus lente (pas d'optimisation ART, Compose en mode débogage) et ne représente pas le démarrage réel. `./gradlew :app:assembleRelease` donne `app/build/outputs/apk/release/app-release-unsigned.apk`. Le signer avec la clé de debug locale (`~/.android/debug.keystore`, jamais dans le dépôt), par exemple avec `apksigner sign --ks ~/.android/debug.keystore --out app-release.apk app-release-unsigned.apk` (outil des build-tools du SDK). Puis désinstaller la version debug et faire `adb install app-release.apk`.
2. Ouvrir l'appli une fois et accepter l'avertissement santé : on mesure le démarrage habituel, pas le premier lancement.
3. Pour se placer dans l'état d'une installation depuis le Play Store (profil appliqué) : `adb shell cmd package compile -m speed-profile -f app.fuel`.
4. Lancer `scripts/cold-start.sh 10` (Git Bash). Le script fait 10 démarrages à froid (arrêt forcé, puis `adb shell am start -W`) et affiche min, **médiane** et max de `TotalTime`. Retenir la **médiane** ; critère : ≤ 2000 ms.
5. Facultatif : refaire la même mesure sur un émulateur milieu de gamme (API 33, 2 Go de RAM) pour le second appareil du critère.

### Batterie sur 6 h (ENF-8, ≤ 5 % imputables à l'appli)
1. S25 chargé à 100 %, débranché. Luminosité automatique, Wi-Fi et données comme en sortie réelle, montre connectée si elle sert habituellement. `adb shell dumpsys batterystats --reset` juste avant le départ (câble débranché ensuite).
2. Créer une séance de 6 h avec plan et horaires (prises toutes les 20 min, rappels d'hydratation activés), puis la démarrer. Écran éteint la plupart du temps ; à chaque rappel, répondre « Pris » ou « Sauté » depuis la notification ou l'écran, comme pendant l'effort.
3. À la fin, appuyer sur « Terminer », rebrancher le câble, puis lancer `adb shell dumpsys batterystats app.fuel > batterie-020.txt` et `adb bugreport` (facultatif, pour Battery Historian). Noter aussi le pourcentage par appli de Réglages > Batterie.
4. Critère : consommation **imputable à l'appli** ≤ 5 % sur 6 h (ligne de `app.fuel` dans le relevé « Estimated power use » / Réglages > Batterie). Joindre le relevé à ce ticket.

### Mode avion réel (ENF-2)
1. Activer le mode avion (Wi-Fi et Bluetooth coupés aussi), sur le S25 avec l'appli déjà installée.
2. Parcours :
   - Nouvelle séance : « Choisir une séance Intervals.icu » doit afficher un message « Hors ligne », et « Récupérer la météo » un message « Pas de connexion ». Puis saisir la température, calculer et enregistrer.
   - Ravito : « Proposer un plan », enregistrer.
   - Horaires : enregistrer.
   - ▶, puis Démarrer : attendre au moins un rappel, répondre « Pris », puis Terminer.
   - Historique : la séance est là ; noter le ressenti.
   - Réglages > Mes données > Exporter : enregistrer le fichier sur le téléphone, puis l'ouvrir pour vérifier qu'il n'est pas vide.
3. Attendu : aucun plantage, aucun écran bloqué, des messages compréhensibles. L'accueil indique « Hors ligne » pour les séances Intervals.icu, s'il y a une clé.
4. Désactiver le mode avion : « Réessayer » charge les séances, « Récupérer la météo » fonctionne. C'est aussi l'appel réel demandé par la note du ticket 011, à refaire à chaque montée de Ktor ou d'OkHttp.

## Comment tester
- `export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"` puis `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **BUILD SUCCESSFUL** le 01/12/2026. Appli : 1011 tests, dont 53 ignorés. Moteur : 407 tests. 0 échec. Lint : 0 erreur (5 avertissements antérieurs). Couverture du moteur vérifiée.
- Tests ciblés :
  - `./gradlew :engine:test --tests '*GaugeRecalculationPerformanceTest*' -i` et `./gradlew :app:testDebugUnitTest --tests '*FuelingRecalculationPerformanceTest*' -i` : les mesures s'affichent (lignes « ENF-9 … ») ;
  - `--tests 'app.fuel.ui.AccessibilityAuditTest'` (liste des écrans audités dans la sortie, et liste détaillée des écarts en cas d'échec) ;
  - `--tests '*ThemeContrastTest*'` (« Contrastes vérifiés : 202 paires ») ;
  - `--tests '*HardcodedColorsGuardTest*'` ;
  - `--tests '*OfflineJourneyTest*'`.
- Manuel : les trois protocoles ci-dessus (porteur).

## Revue et QA (01/12/2026, revue de code et QA fusionnées)

**Verdict : favorable, avec réserves.** Le code de production (une ligne, `UpcomingTiles.kt`) est juste. Les outils de test sont solides et stables. Un test du ticket était instable (BUG-092, corrigé dans les tests par la QA). Un contraste reste sous le seuil, à trancher par le porteur (BUG-091). ENF-8, la mesure du démarrage sur le S25 et l'essai réel en mode avion restent à faire par le porteur.

### Commandes
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **BUILD SUCCESSFUL**, 2 passages complets de suite avec `--rerun-tasks` après les ajouts de la QA. Appli 1 020 tests (54 ignorés), moteur 407, data 158 (1 ignoré), réseau 70 ; 0 échec. Lint : 0 erreur (avertissements antérieurs : 5 appli, 1 data, 1 réseau). Couverture du moteur vérifiée.
- Le **1er passage complet** (avant correction) a échoué : `AccessibilityAuditTest` thème clair, « [Fiche de séance] navigation impossible : Failed to inject touch input. » → **BUG-092**.

### Performance (ENF-9) — 3 passages de suite (`--rerun`)
| Passage | Moteur, jauges 40 lignes (médiane / p95 / pire) | Moteur, « Proposer un plan » 40 favoris | Écran Ravito, « + / − » 12 lignes |
|---|---|---|---|
| 1 | 0,018 / 0,044 / 0,30 ms | 7,9 / 10,4 / 10,5 ms | 0,054 / 0,18 / 0,83 ms |
| 2 | 0,025 / 0,079 / 0,25 ms | 7,9 / 10,0 / 12,2 ms | 0,062 / 0,18 / 0,26 ms |
| 3 | 0,032 / 0,087 / 0,33 ms | 7,9 / 10,1 / 10,2 ms | 0,065 / 0,18 / 0,43 ms |

- **Fiabilité en CI** : bonne. Les assertions portent sur la médiane et le 95e centile après échauffement, pas sur le pire essai. Marges : × 300 sur le budget de 10 ms (jauges), × 12 sur 100 ms (proposition, médiane), × 500 (écran Ravito). Un runner 5 fois plus lent reste très loin des seuils. Le test de l'écran vérifie aussi que chaque appui recalcule bien les jauges (`check(evaluation !== before)`) : il ne peut pas mesurer du vide.
- **Pertinence des seuils** : ces tests protègent contre une régression d'algorithme (complexité). Ils ne prouvent pas les 100 ms **sur téléphone** : la JVM d'un PC n'est pas ART. Le budget de 10 ms sur la médiane du moteur compense en partie. La preuve sur appareil reste la mesure du porteur.
- Détail : le moteur affiche les nombres avec une virgule (JUnit 5, locale fr) et l'appli avec un point (Robolectric, locale en-US). C'est sans effet.

### Accessibilité minimale (ENF-10 / ENF-11)
- **Taille de mise en page plutôt que `touchBoundsInRoot`** : choix justifié. Compose étend la zone tactile de tout élément cliquable à 48 dp : la règle ne trouverait jamais rien. La mise en page inclut la marge `minimumInteractiveComponentSize` de Material 3, qui est la vraie intention. Limite (documentée par un test QA) : une marge extérieure posée **avant** le clic (`Modifier.padding(12.dp).size(24.dp).clickable`) passe l'audit. L'audit garantit donc une zone tactile de 48 dp, pas un élément **visible** de 48 dp. C'est le niveau minimal décidé par le porteur.
- **Règle « image annoncée sans description »** : quasi vide par construction. Compose ne pose `Role.Image` que si une description existe. Sans effet pratique, car les icônes porteuses de sens sont vérifiées par les tests des tickets.
- **Couverture complétée par la QA** (`AccessibilityAuditExtraScreensTest`, clair et sombre) : menu « Ajouter » de l'accueil, planning de la semaine, dialogues de confirmation « Supprimer la séance » et « Effacer les horaires ». **0 écart.** La QA a aussi vérifié que l'audit lit les fenêtres de dialogue : un bouton fautif dans un `AlertDialog` est bien trouvé (`AccessibilityAuditRulesTest`).
- **Robustesse** (BUG-092) : l'historique et le Ravito étaient audités sans attendre leurs données Room. La QA a ajouté les attentes. Les messages d'échec donnent maintenant la cause.

### Contrastes
- **Calcul WCAG** : juste. `Color.luminance()` de Compose applique la formule de luminance relative sRGB. Le seuil de linéarisation 0,04045 au lieu de 0,03928 est sans effet sur 8 bits. Composition alpha correcte : l'avant-plan est posé sur le fond. Valeurs de référence ajoutées par la QA : #777777 sur blanc = 4,48:1, #595959 = 7,00:1.
- **Correction `UpcomingTiles.kt`** : bonne. Zones 1-2 à 70 % = 3,4:1 en clair. Elle passe par une constante nommée. Le test lit la vraie fonction `zoneColor`.
- **Barre neutre « intensité inconnue »** mesurée : **1,78:1 en clair, 2,22:1 en sombre** (estimée à 1,6:1 dans la fiche). Sous 3:1 → **BUG-091**, test `@Ignore` prêt, décision du porteur.
- **Ajout de la QA** : pictogramme d'un produit sur sa pastille teintée (`ProductIconBadge`, 4 accents, 2 fonds, 2 thèmes) : 16 paires, toutes ≥ 3:1. Total : 218 paires.

### `HardcodedColorsGuardTest`
- Comparaison **exacte** avec la liste des exceptions : une exception devenue inutile fait aussi échouer le test. Les 2 exceptions sont justifiées : écran toujours noir, valeurs identiques à `LiveSessionPalette`, remplacement prévu au P1 de l'ADR 009, qui les cite nommément.
- **Renforcé par la QA** : l'expression ne voyait que `Color(0x…)` et les couleurs nommées. Elle voit maintenant aussi `Color(red = …)`, `Color(0.1f, …)`, `Color(255, …)`, `Color.hsv/hsl` et `parseColor`, avec un test de l'expression elle-même. Aucun nouveau cas dans le code.
- Limite restante : seuls les pictogrammes de `res/drawable` sont lus, pas d'éventuels `drawable-*`. Aucun n'existe aujourd'hui.

### `OfflineJourneyTest` (ENF-2)
- La simulation est fidèle au niveau HTTP. Les **vrais** clients Ktor (Open-Meteo, Intervals.icu) sont branchés sur un moteur qui lève `UnknownHostException`, l'erreur typique du mode avion. Le test ne simule pas `ConnectivityManager` ; l'appli ne l'utilise pas (recherche dans `app/src/main`), donc rien ne manque. Ravito, horaires et prise passent par les méthodes des ViewModels et du contrôleur, pas par des appuis à l'écran (déjà couverts par les tests des tickets).
- **Corrigé par la QA** : le compteur commun `networkAttempts >= 2` passait aussi avec 2 essais du **même** service. Il y a maintenant un compteur par service, chacun ≥ 1.
- **Tutoiement** : « Pas de connexion : saisis la température à la main. » est tutoyé. « Hors ligne — impossible de charger les séances. », « Pas de connexion à Internet. » et « Réessayer » sont impersonnels. Aucun vouvoiement.

### `scripts/cold-start.sh`
- Correct : `am start -W -n app.fuel/app.fuel.MainActivity` (paquet et activité vérifiés), arrêt forcé avant chaque essai, médiane juste en nombre pair ou impair. Vérifié avec un faux `adb` : 4 essais 1500/900/1200/2100 → médiane 1350 ; 3 essais → 1200. Aucun secret : le protocole renvoie à la clé de debug locale, jamais au dépôt.
- La QA l'a rendu exécutable (`100755`) ; il était en `100644`, donc `scripts/cold-start.sh 10` échouait hors Git Bash.
- Remarques mineures : avec plusieurs appareils sans `ANDROID_SERIAL`, le message dit « Aucun appareil adb disponible » ; avec 0 essai, le script s'arrête sur une variable vide. Sans conséquence avec le protocole.

### Baseline Profile
La justification est recevable : profil des bibliothèques déjà présent dans l'APK release, génération impossible sans appareil en CI. À reconsidérer seulement si la mesure du S25 dépasse 2 s.

### Critères d'acceptation
| Critère | Résultat |
|---|---|
| ENF-9 recalcul des jauges ≤ 100 ms | **OK** sous JVM (3 passages stables) ; sur appareil, seulement l'ordre de grandeur |
| ENF-9 démarrage à froid ≤ 2 s (S25, émulateur) | **Non vérifié** : appareil requis. Script prêt et vérifié |
| ENF-10 cibles ≥ 48 dp | **OK** (zone de mise en page, 20 écrans + premier lancement + menu, planning et dialogues, 2 thèmes) |
| ENF-10 contraste AA | **OK pour 218 paires** ; **KO barre neutre** (BUG-091, décision du porteur) |
| ENF-10 mode sombre complet | **OK** (garde-fou des couleurs, `values-night`) |
| ENF-11 libellés (niveau minimal, sans TalkBack) | **OK** |
| ENF-2 parcours en mode avion | **OK** en test ; essai réel par le porteur |
| ENF-8 batterie 6 h | **Non vérifié** : protocole prêt, mesure du porteur |

### Fichiers de la QA
- Nouveau : `app/src/test/kotlin/app/fuel/ui/AccessibilityAuditExtraScreensTest.kt`.
- Modifiés : `AccessibilityAuditTest.kt` (BUG-092), `AccessibilityAuditRulesTest.kt` (dialogue, limite de la marge), `ThemeContrastTest.kt` (pastilles, barre neutre, références), `HardcodedColorsGuardTest.kt` (expression élargie), `OfflineJourneyTest.kt` (compteurs par service), `scripts/cold-start.sh` (exécutable).
- Bugs : BUG-091 (ouvert), BUG-092 (corrigé dans les tests).

## Correction CI (développeur, 01/12/2026) — PR #60

### Échec de `FuelAppTest.firstLaunchShowsTheHealthDisclaimer`
- **Cause, confirmée par un test sonde** (écriture du profil dans un test, lecture dans le suivant : la valeur est retrouvée) : le DataStore du profil (`Context.profileDataStore`, délégué `preferencesDataStore`) est créé une seule fois par processus et garde ses données en mémoire. Sous Robolectric, il survit d'un test à l'autre dans la même JVM, alors que l'application et ses fichiers sont recréés.
- Le test « first launch… » de `AccessibilityAuditTest` accepte l'avertissement santé via `FuelApp()`. Quand il passe avant `FuelAppTest` dans la même JVM (ordre variable en CI), l'avertissement n'apparaît plus.
- **Correction** :
  - nouvel outil `testing/ProductionProfile.kt` (`resetProductionProfile()`), qui vide ce DataStore ;
  - `AccessibilityAuditTest` le vide avant et après chaque test ;
  - `FuelAppTest` le vide avant chaque test et ne dépend donc plus de l'ordre.

### Échec de `PrecalculationAfterDeleteTest:312` (une position de trop)
- **Cause** (sensible à la charge) : l'accueil relançait une passe de pré-calcul à **chaque** réémission de la liste des séances enregistrées. Room réémet cette liste à chaque écriture d'une table liée (statut, plan, prises), et `collectLatest` annulait alors la passe en cours, après la demande de position, pour la refaire. Selon le moment où ces réémissions arrivaient, la position était demandée deux fois.
- **Correction dans le code** (`HomeScreen.kt`) : la passe ne dépend plus que des identifiants des séances enregistrées, de la liste reçue, de son heure et du profil, avec `distinctUntilChanged`. Une réémission identique ou un simple changement de statut ne relance plus rien. Cela évite aussi des demandes de position inutiles sur le téléphone.

### Vérification
`./gradlew :app:testDebugUnitTest --rerun` lancé deux fois : 1020 tests, 53 ignorés, 0 échec à chaque fois. `spotlessCheck lint assembleDebug` OK.
