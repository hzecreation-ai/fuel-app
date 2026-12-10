# Ticket 077 — Premier lancement et profil (J)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : M
- **Dépendances** : 058, 059, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.1 ; tickets 009, 041 ; INF-1, PRO-1
- **Parallélisme** : en même temps que 078 et 079 (ce ticket possède `feature/onboarding/*` et `feature/profile/ProfileFormFields.kt` ; l'écran « Profil » des réglages, dans `SettingsScreens.kt`, appartient à 078 mais réutilise ces champs) et que les autres écrans.

## Objectif
Le premier lancement de J : une étape par écran, titre en phrase, une grande forme tonale par étape en illustration, progression « 2 sur 4 » en texte. Les champs du profil, partagés avec les réglages, prennent le style de J.

## Périmètre
- `OnboardingScreen.kt`, `HealthDisclaimer.kt` : avertissement santé (texte complet dans un bloc, case à cocher obligatoire), sport principal en `ChoiceGroup` de grandes tuiles, profil (FTP, poids, transpiration, tous facultatifs), notifications, guide rappels et batterie ; une forme de nutriment tonale (gemme, fleur, arche) par étape ; « Continuer » en `FloatingBottomAction`.
- `ProfileFormFields.kt` : `FuelNumberField` et `ChoiceGroup` (utilisés aussi par le profil des réglages).
- Premier lancement : c'est aussi l'occasion de dire le code des formes (« fleur = glucides, arche = eau, gemme = sodium ») dans une phrase, sans écran de plus (proposition du designer, risques de J).

## Critères d'acceptation
- [ ] CA1 : fond et action respectent le thème (citron en sombre, encre en clair).
- [ ] CA2 : « Continuer » n'est jamais masqué par le clavier ; désactivé tant que l'avertissement n'est pas accepté.
- [ ] CA3 : à 200 %, le texte de l'avertissement défile sans coupe.
- [ ] CA4 : le texte santé est identique à l'actuel, au tutoiement.
- [ ] CA5 : erreur de saisie sous le champ (contour + icône + phrase) ; valeurs facultatives toujours facultatives.

## Tests existants impactés
`OnboardingFlowTest`, `OnboardingScreenTest`, `OnboardingQaTest`, `ProfileFormTest`, `ProfileFormQaTest`, `ProfileScreenTest` : textes conservés. `OnboardingFlowTest` attend l'accueil par `home_title` : remplacé par l'étiquette du titre de l'accueil (fait au 063).

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : chaque étape, avertissement non accepté, erreur de saisie → `docs/captures/077-*.png`. Installation sur le S25 (après effacement des données de l'appli, avec l'accord du porteur) ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)
Branche `feature/077-premier-lancement-et-profil` (depuis `develop`). Aucun ViewModel, moteur, donnée, modèle pur (`ProfileForm`) ni composant du kit modifié ; `SettingsScreens.kt` (078) n'est pas touché : l'écran Profil des réglages prend le nouveau style par les champs partagés.

### Ce qui est fait
- `OnboardingScreen.kt` :
  - fond `background` du thème, une étape par écran : progression en texte (« Étape 2 sur 3 », masquée si seule une nouvelle version de l'avertissement est demandée), **grande forme tonale** (gemme pour l'avertissement, fleur pour le sport, arche pour les précisions ; 116 dp, 56 dp au-delà de 130 % de police, décorative), titre en phrase `displaySmall` ;
  - avertissement : texte complet dans un bloc connecté, case obligatoire accolée en dessous (même groupe) ;
  - sport : intro, **phrase du code des formes** (« la fleur pour les glucides, l'arche pour l'eau, la gemme pour le sodium »), sport principal en grandes tuiles ;
  - action du bas en `ActionPair` dans `FloatingBottomAction` (au-dessus de la barre système **et du clavier**, hors du défilement, CA2) : « Accepter et continuer » (inactif tant que la case n'est pas cochée, consigne « Coche la case pour continuer. » au-dessus), « Continuer » (inactif sans sport), « Retour » + « Terminer » (inactif si saisie invalide) ;
  - défilement remis en haut à chaque étape ; appui hors d'un champ ⇒ clavier fermé ; retour système de l'étape 3 vers l'étape 2 conservé (BUG-004).
  - `DisclaimerText` : paragraphes en `Column` espacée de 12 dp (avant : 12 dp sous chaque paragraphe, y compris le dernier) et paramètre `modifier`. Texte inchangé (CA4). Seul effet sur « À propos » (079) : 12 dp de moins sous le dernier paragraphe.
- `ProfileFormFields.kt` (accueil **et** profil des réglages) :
  - sport principal : `ChoiceGroup` plein (`Prominent`) à icônes de sport ;
  - FTP et poids : `FuelNumberField` (erreur sous le champ : contour corail + icône + phrase, état d'erreur sémantique ; aide sinon) — CA5 ;
  - transpiration : `ChoiceGroup` Légère / Moyenne / Forte, explication du niveau choisi dessous ;
  - hydratation : « Boire toutes les » + `ChoiceGroup` 10 / 15 / 20 min (comme l'écran des horaires), phrase entière en description de chaque option ; case « gorgées » inchangée ;
  - titres de section en `SectionHeader` du kit ; `CheckRow` reçoit un paramètre `modifier` facultatif (rétrocompatible). `ChoiceRow` et `SectionTitle` sont gardés tels quels (encore utilisés par la nouvelle séance et un test du kit).
- Textes : `res/values/strings_onboarding_j.xml` (code des formes, « Boire toutes les », « %d min » avec espace insécable).

### Libellés renommés
Aucun. Libellés ajoutés : `onboarding_shapes_code`, `profile_hydration_rhythm_label`, `profile_hydration_rhythm_choice`.

### Tests
- **Adaptés** (aucun retiré) : `OnboardingScreenTest` et `OnboardingFlowTest` : `performScrollTo()` avant l'appui sur un sport. Sur l'écran Robolectric par défaut (320 × 470 dp), les tuiles sont sous l'illustration et l'intro, donc sous l'action flottante ; l'appui sans défilement tombait sur l'action.
- **Nouveaux** : `OnboardingJScreenTest` (Robolectric, 360 × 780 dp, rendu natif) : forme de chaque étape ; texte santé identique à une copie de référence et version 1 (CA4) ; fond et action principale aux couleurs du thème en sombre (citron) et en clair (encre), mesurés sur le rendu (CA1) ; à 200 % en sombre, avertissement parcouru sans ellipse ni mot coupé, action à l'écran sans défiler et inactive, consigne affichée (CA2, CA3) ; case cochée ⇒ action active ; tuiles de sport ≥ 56 dp, coche sur le choix, « Continuer » inactif sans sport ; erreurs FTP et poids sous les champs à 200 % (état d'erreur, phrases, « Terminer » inactif, aucune coupe) ; champs vides sans erreur et « Terminer » actif (CA5).
- `OnboardingJCaptureTest` : captures (ignoré sans `FUEL_CAPTURES_DIR`).
- Suite complète : appli 1 597 tests (112 ignorés), données, moteur ; spotless, lint, assemblage verts.

### Captures
`docs/captures/077-{avant,apres}-*.png` (non versionnées) : avertissement non coché et coché, sport vide et choisi, précisions, précisions en erreur, profil des réglages ; clair et sombre, 100 % et 200 %, 360 × 780 dp.

### Comment tester
1. Effacer les données de l'appli (accord du porteur), lancer : étape 1 « Avant de commencer », gemme, texte dans un bloc ; « Accepter et continuer » grisé, consigne au-dessus ; cocher ⇒ actif.
2. Étape 2 : fleur, phrase du code des formes, tuiles Vélo / Course à pied / Trail (choisie : citron en sombre, encre en clair, coche) ; « Continuer » grisé tant qu'aucun sport.
3. Étape 3 : arche ; taper 700 en FTP : contour corail, icône et phrase sous le champ, « Terminer » grisé ; clavier ouvert, « Retour » / « Terminer » restent au-dessus du clavier. Vider les champs : « Terminer » actif (facultatifs). Retour système ⇒ étape 2, saisie gardée.
4. Réglages > Profil : mêmes champs (tuiles, champs J, transpiration et rythme en groupes).
5. Police système à 200 % : l'avertissement défile, aucun mot coupé ; la paire de l'étape 3 s'empile.

### Hypothèses
- **Notifications, guide rappels et batterie** (cités dans le périmètre) : l'accueil actuel n'a **pas** ces étapes (3 étapes : avertissement, sport, précisions ; l'autorisation des notifications est demandée au premier démarrage d'une séance). Les ajouter changerait le parcours et le ViewModel, hors du cadre du 024 (§4 : parcours inchangés). Progression donc « sur 3 », pas « sur 4 ». À trancher par le PO / le porteur si ces étapes sont voulues (ticket à part).
- Libellés « FTP (W) » et « Poids (kg) » gardés (cherchés par les tests) : pas d'unité séparée à droite du champ, pour ne pas l'écrire deux fois.
- Code des formes dit à l'étape « sport » (première étape après l'avertissement, qui est déjà long), en texte secondaire sous l'intro.
- « Terminer » reste inactif si une saisie est invalide (règle actuelle du 009 conservée) ; l'erreur est déjà visible sous le champ dès la saisie.
- Piège Robolectric (§59.1, §66) : aucun dialogue à champ sur ces écrans, rien à contourner.

## Revue + QA (02/12/2026)
**Verdict : vert**, sous réserve de la vérification sur le S25 et de l'accord du porteur. Aucun bug ouvert (BUG-148 et BUG-149 non utilisés). Détail : `docs/tests.md` §71.

### Revue
- Conforme au §3.1 : une étape par écran, progression en texte, forme tonale par étape (gemme / fleur / arche, cohérente avec la phrase du code des formes), titre `displaySmall`, avertissement dans un bloc connecté avec la case accolée, action en `ActionPair` dans `FloatingBottomAction` (au-dessus de la barre système et du clavier). Kit réutilisé (`ChoiceGroup`, `FuelNumberField`, `SectionHeader`, `SegmentedGroup`), rien refait en double.
- Hors périmètre : rien. Aucun ViewModel, moteur, donnée, modèle pur ni composant du kit modifié ; aucune valeur visuelle en dur ajoutée dans `feature/` (les `12.dp` / `56.dp` de `CheckRow` et `ChoiceRow` sont antérieurs).
- CA4 : aucune ressource `disclaimer_*` touchée ; texte comparé à une copie de référence.
- Champs partagés avec les réglages (078) : signatures publiques inchangées, `CheckRow` gagne un `modifier` facultatif ; le travail en cours du 078 (`SettingsScreens.kt`, `FuelTextField` + `visualTransformation`) appelle les mêmes signatures et ne touche pas `ProfileFormFields.kt`. Fusion sans conflit avec `develop` et avec la branche du 079.
- `DisclaimerText` (« À propos », 079) : 12 dp de moins sous le dernier paragraphe, suivi d'un `SectionHeader` qui porte son propre écart : acceptable.
- Hypothèse « pas d'étapes notifications / rappels / batterie » : juste. Elles n'existent pas dans l'accueil actuel et les ajouter changerait le parcours (§4 du 024). Le « 2 sur 4 » du ticket est à corriger, ou un ticket à part à ouvrir si le PO / porteur les veut.
- « Terminer » inactif si saisie invalide : règle du 009 conservée, l'erreur est visible sous le champ dès la saisie.
- Captures : lisibles, sans débordement ; à 200 %, les tuiles de sport passent sur deux lignes proprement, la paire de l'étape 3 s'empile.

### Corrigé en QA (petit défaut sûr)
- Espace insécable entre nombre et unité dans `profile_ftp_help`, `profile_ftp_error_range`, `profile_weight_help`, `profile_weight_error_range` : à 200 %, « W. » tombait seul sur sa ligne (capture du profil des réglages). Test QA-077-07.

### Tests ajoutés
`OnboardingJQaTest` (7 cas, QA-077-01 à 07) : case cochée / décochée à l'écran, saisie réelle FTP / poids, chaque étape et le profil des réglages à 200 % sur 360 dp (aucune coupe, cibles ≥ 48 dp), rythme pour boire en choix groupé, contrastes AA clair et sombre, unités insécables. Suite complète : appli 1 604 tests (112 ignorés), données 158 (1 ignoré), moteur 439 ; spotless, lint, assemblage verts.

### À vérifier sur le S25
- Effacement des données (accord du porteur) puis parcours complet ; clavier réel à l'étape 3 (paire au-dessus, et à 200 % la zone restante montre un champ entier et sa phrase d'erreur) ; mort réelle du processus à l'étape 3 (reprise à l'étape « sport ») ; lisibilité en plein soleil.
