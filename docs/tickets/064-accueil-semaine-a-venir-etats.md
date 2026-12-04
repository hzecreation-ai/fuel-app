# Ticket 064 — Accueil J (2/2) : bande de la semaine, séances à venir, états, « Tout voir »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (02/12/2026)
- **Taille** : M
- **Dépendances** : 063 (mêmes fichiers), 060 (`WeekStrip`)
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`WeekStrip`, `SegmentedGroup`, `StatusPill`, `EmptyState`, `ErrorBanner`, `LoadingBlock`), §3.2 ; planche 1 écrans 1 et 4 ; tickets 022, 025, 026, 036, 043, 045, RAV-2 (modèles)
- **Parallélisme** : en même temps que les tickets d'autres écrans (065 à 079), pas avec 063.

## Objectif
Sous le bloc héros : la semaine en bande de 7 jours, puis les séances à venir en liste segmentée qui commence par le jour ; états vide, chargement et erreur d'Intervals.icu dans le style de J ; même style pour l'écran « Tout voir ».

## Périmètre
- `UpcomingSection.kt`, `UpcomingTiles.kt` (dont `UpcomingWeekScreen`), `HomeScreen.kt` (section « Cette semaine », modèles) : adoption de `WeekStrip`, `SegmentedGroup` / `SegmentedItem`, `SectionHeader` (« Tout voir »), `StatusPill` (« À composer » ambre, « Terminée » indigo 045, « Enregistrée »), `EmptyState` (« Rien de prévu. On planifie ? »), `LoadingBlock`, `ErrorBanner` (hors ligne, clé refusée, « Connecter Intervals.icu »).
- Contenu d'une ligne : jour (abrégé + numéro), nom, sport (icône + mot), heure, durée, origine (Intervals.icu écrit en toutes lettres) ; profil d'intensité du 026 conservé s'il tient (sinon reporté dans « Tout voir », à valider avec le porteur).
- Modèles de séance (RAV-2) : en liste segmentée, même action qu'aujourd'hui.
- Un appui sur un jour de la bande : fait défiler jusqu'à la première séance de ce jour (proposition ; à défaut, la bande n'est qu'indicative — à trancher avec le porteur à la validation).
- Garde-fou 061 : retrait des exceptions `UpcomingSection.kt` et `UpcomingTiles.kt`.

## Critères d'acceptation
- [ ] CA1 : la bande montre la semaine en cours du lundi au dimanche (comme la maquette), aujourd'hui repérable sans la couleur, un point sous chaque jour qui a une séance (test JVM de la construction des 7 jours, test Compose des descriptions).
- [ ] CA2 : une séance à venir = une ligne entière cliquable ≥ 56 dp, même destination qu'aujourd'hui (fiche 045, séance enregistrée 022, calcul direct) — tests existants verts.
- [ ] CA3 : le dernier élément n'est jamais caché par la barre flottante (marge de 062).
- [ ] CA4 : états vide, chargement et erreur : le reste de l'accueil reste utilisable ; l'erreur propose l'action actuelle (réessayer ou connecter).
- [ ] CA5 : « Tout voir » : même style de liste, groupée par jour, barre du haut de J.
- [ ] CA6 : rendu clair / sombre, 100 % / 200 % ; aucune valeur ni nom de séance tronqué en ellipse au point de devenir illisible (2 lignes max puis ellipse sur le nom seulement).

## Tests existants impactés
`UpcomingQaTest`, `HomeUpcomingScreenTest`, `UpcomingDoneTest`, `UpcomingTilesCaptureTest` : textes conservés ; mises à jour limitées aux libellés que J renomme (listés ici). Tests de couleur des zones d'intensité (`ThemeContrastTest`, barres du 026) : paires mises à jour si les barres changent de fond.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : accueil complet (semaine chargée, vide, hors ligne), « Tout voir » → `docs/captures/064-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Décision du porteur (01/12/2026)
Un appui sur un jour de la bande de la semaine fait **défiler jusqu'aux séances de ce jour** (proposition de l'architecte retenue). La bande devient donc interactive : chaque jour doit offrir une cible d'au moins 48 dp (bande qui défile ou cible élargie, à régler avec les spécifications 024-j-specs.md).

## Réalisation (développeur, 02/12/2026)

Branche `feature/064-accueil-semaine-a-venir-etats` (partie d'`integration/024-vague1`). Comprend aussi **BUG-115**, **BUG-106** et la vignette « À compléter » rognée à 200 % (QA du 063).

### Fait
- `feature/home/HomeWeekModel.kt` (nouveau, **pur**, testé en JVM) : semaine du lundi au dimanche (CA1), lignes de la liste = séances prévues de l'appli + séances Intervals.icu, **sans** la séance du bloc héros, et sans doublon (une séance Intervals.icu enregistrée présente dans la liste de l'appli n'est montrée qu'une fois, par sa ligne de l'appli) ; ordre : jour, heure connue avant heure inconnue (comme BUG-115), heure, appli d'abord, séances sans date à la fin ; nombre de séances par jour pour la bande (héros compris) ; première ligne d'un jour (cible du défilement).
- `HomeScreen.kt` : titre → bandeau d'erreur Intervals.icu (sous le titre, §3.2) → bloc héros → « Cette semaine » (`SectionHeader` + « Tout voir » si Intervals.icu est connecté) → `WeekStrip` interactive → liste segmentée → « Partir d'un modèle ». **Décision du porteur** : un appui sur un jour fait défiler jusqu'à sa première séance (ou jusqu'au bloc héros si c'est sa seule séance) et entoure le jour ; les jours sans séance ne sont pas des cibles (règle du kit 060). Marge de fin de 062 conservée (CA3).
- `UpcomingTiles.kt` : ligne Intervals.icu (`IntervalsRow`) et ligne de l'appli (`AppRow`), `SegmentedItem` ≥ 56 dp : jour (« ven. » / « 4 »), nom (2 lignes puis « … » sur le nom seulement ; au-delà de 130 % de police, le jour passe au-dessus du nom et le nom a 4 lignes), icône du sport + « Vélo · 09:30 · 2 h 30 · Intervals.icu » (heure absente si inconnue), pastilles `StatusPill` (« Terminée » indigo, « Enregistrée », « À compléter », « Course A » ; appli : « À composer » ambre, « Horaires à caler », « Horaires à recalculer »), profil d'intensité du 026 **conservé** sous les lignes Intervals.icu qui ont des étapes. « Tout voir » (`UpcomingWeekScreen`) : même ligne, groupée par jour, barre du haut de J, chargement en `LoadingBlock`, échec en `ErrorBanner`.
- `UpcomingSection.kt` : section de l'accueil, modèles en liste segmentée (même action, même libellé lu « Nouvelle séance avec le modèle … »), états communs avec la liste de Nouvelle séance (076) : `ErrorBanner` (hors ligne avec l'heure, clé refusée → « Vérifier la clé », service → « Réessayer »), `LoadingBlock` (« Chargement des séances »), « Connecter Intervals.icu » en ligne segmentée.
- Ligne d'une séance de l'appli (remplace les cartes 031 / 047) : l'appui ouvre son plan (même écran que « Ravito » avant, et qu'une séance Intervals.icu enregistrée) ; « lecture » 48 dp si elle est prête (040) ; menu « ⋮ » : « Caler les horaires » (dès qu'un ravito existe), « Modifier la séance », « Supprimer » (confirmation 023). Le menu du bloc héros d'une séance prête propose aussi « Caler les horaires ».
- `CardButtonLayout.kt`, `PlannedStepButtons.kt` **supprimés** (plus aucun usage), avec `PlanIconsRow` (rangée d'icônes du plan, `PlanPreview.kt` ne garde que le modèle pur), `strings_home.xml`, `strings_home_steps.xml`, `ic_step_done`, `ic_step_pending`, `ic_week`.
- Garde-fou 061 : exceptions `UpcomingSection.kt` et `UpcomingTiles.kt` retirées (il ne reste que `ScheduleTimelineView.kt`, 070).
- Textes : `res/values/strings_home_week.xml` (tutoiement sans objet) ; BUG-115 dans `strings_home_j.xml`.

### Libellés renommés ou retirés (tests mis à jour dans la PR)
- « Séances à venir » + « Intervals.icu · 7 prochains jours » et « Séances prévues » (accueil) → **« Cette semaine »** (`home_week_title`). `upcoming_title` / `upcoming_subtitle` restent pour « Tout voir » et la liste de Nouvelle séance ; `home_planned_title`, `home_plan_ready`, `home_plan_none`, `home_template_item`, `home_template_new_session` (`strings_fueling.xml`, fichier du 066) et `session_delete_for` (`strings_session_edit.xml`, 075) deviennent inutilisés : **à retirer au 080** (lint `UnusedResources`).
- Boutons « Ravito » / « Horaires » de la carte (`home_step_*`) → appui sur la ligne et « Caler les horaires » au menu « ⋮ » ; « Modifier la séance » / « Supprimer » (boutons) → menu « ⋮ ». Pastilles « À composer », « Horaires à caler », « Horaires à recalculer ».
- Vignette « Tout voir » → lien « Tout voir » du titre de section (même description « Tout voir : planning de la semaine »).
- « Nouvelle séance avec ce modèle » (bouton) → ligne du modèle (description inchangée).

### Tests
- Nouveaux : `HomeWeekModelTest` (JVM, CA1 et liste), `HomeHeadlineUnknownTimeTest` (JVM, BUG-115 CA1 à CA8 + changement d'heure), `HomeWeekListTest` (Compose 360 dp : descriptions de la bande, défilement vers un jour et jour entouré, ligne de l'appli et son menu, modèle, BUG-115 CA9), `HomeWeekCaptureTest` (captures).
- Mis à jour : `HomeUpcomingScreenTest` (lignes au lieu des vignettes ; la liste montre toutes les séances, plus de limite à 3 ; la semaine vide n'est plus dite deux fois : seul l'état vide du héros), `HomeStartButtonTest`, `HomeHeroBlockTest`, `HomeHeroQaTest` (périmètre borné à « Cette semaine »), `FuelingScreenTest`, `SessionEditScreenTest`, `NavigationShellTest`, `ThemeColorsCaptureTest`, `KitInputsContrastQaTest` et `KitInputsCatalog` (BUG-106), `VisualTokensGuardTest`.
- **Retirés, avec raison** : `CardButtonLayoutTest`, `PlannedStepButtonsTest`, `PlannedStepButtonsWrapQaTest` (composants supprimés : la ligne J n'a plus de boutons d'étape ; l'état des étapes est couvert par `PlannedSessionStepsTest`, `PlannedStepsQaTest` et les pastilles de `HomeStartButtonTest`) ; `HomePlannedCardTest`, `HomePlannedCardQaTest` (carte et rangée d'icônes du plan supprimées ; le regroupement des produits reste testé par `PlanPreviewTest` / `PlanPreviewQaTest`, l'appui et le menu par `HomeWeekListTest`, l'origine par `HomeUpcomingScreenTest`).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.*"` (dont `HomeWeekModelTest`, `HomeHeadlineUnknownTimeTest`, `HomeWeekListTest`).
- Suite complète verte le 02/12/2026 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu> ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.HomeWeekCaptureTest"` → `docs/captures/064-apres-{semaine,vide,hors-ligne,tout-voir}-{clair,sombre,200}.png` ; avant (même test sur `1c90909`, `FUEL_CAPTURES_STAGE=avant`) : `064-avant-*.png`. Fenêtre de 360 × 2200 dp pour montrer tout l'accueil.
- Sur le S25 : appui sur un jour de la bande (défilement, contour, y compris aujourd'hui), ligne d'une séance (plan), menu « ⋮ », « lecture » d'une séance prête, « Tout voir », mode avion (bandeau), clé effacée (« Connecter Intervals.icu »).

### Hypothèses (à valider en revue / par le PO et le porteur)
- Ligne d'une séance de l'appli : appui = plan (« Composer le ravito ») ; « Caler les horaires », « Modifier », « Supprimer » au menu « ⋮ » ; « lecture » gardée sur la ligne (040). La rangée d'icônes des produits (031) disparaît, remplacée par la pastille d'étape (comme le bloc héros du 063) ; `PlannedSession.plan` reste calculé par le ViewModel (à revoir au 080).
- Profil d'intensité (026) gardé sous la ligne (24 dp) quand la séance a des étapes ; sans étapes, plus de barre neutre.
- La liste montre toutes les séances connues (appli : 5 au plus, règle du ViewModel ; Intervals.icu : 7 jours) ; la bande ne montre que la semaine en cours, « Tout voir » les 7 prochains jours d'Intervals.icu.
- Heure inconnue (date seule ou minuit pile, BUG-115) : aussi sans heure dans les lignes de l'accueil et de « Tout voir ».
- Semaine vide : l'état vide du bloc héros suffit (pas de bande vide, pas de second message) ; sans clé : ligne « Connecter Intervals.icu ».
- Bandeau d'erreur sous le titre (§3.2), au-dessus du bloc héros.

## Revue + QA (02/12/2026)

Tête relue `96e3b28`, comparée à `origin/develop`. Détail des cas : `docs/tests.md` §62.

**Verdict : favorable, sous réserve de l'accord du porteur sur les choix ci-dessous** (aucun bloquant ; un bug mineur ouvert, BUG-127).

### Revue
- Périmètre respecté : aucun ViewModel, moteur ni donnée modifiés ; `HomeHeadlineModel` (BUG-115) et `HomeWeekModel` purs, fuseau injecté ; `WeekStrip` (BUG-106) seule retouche du kit ; kit réutilisé (`SegmentedItem`, `StatusPill`, `SectionHeader`, `ErrorBanner`, `LoadingBlock`), rien refait en double ; garde-fou 061 vert sans les exceptions.
- Pas de doublon héros / liste, ni séance Intervals.icu enregistrée affichée deux fois (testé en JVM). Limite acceptable : au-delà des 5 séances de l'appli lues par le ViewModel, une séance Intervals.icu enregistrée réapparaît en ligne Intervals.icu « Enregistrée » (une seule fois).
- BUG-115 : les 9 critères sont tenus (CA1 à CA8 en JVM, CA9 en Compose), y compris minuit pile, heure connue avant inconnue, jour calendaire d'abord, fin du jour au changement d'heure.
- BUG-106 : corrigé (contour `onPrimary` sur la pilule d'aujourd'hui, paire de contraste ajoutée).
- Vignette « À compléter » rognée à 200 % : disparue avec les vignettes ; la pastille passe à la ligne (capture QA).
- Tests retirés : raisons justes ; chaque action (ravito, horaires, modifier, supprimer confirmé, démarrer) reste accessible et testée ; j'ai ajouté le test de la suppression confirmée/annulée et de l'absence de « Caler les horaires » sans ravito (le test du développeur ne validait pas la confirmation).

### Corrigé en QA
- `ui/components/SectionHeader.kt` : 8 dp après le titre quand il y a un lien. À 200 %, « Cette semaine » et « Tout voir » se touchaient (2 dp, visible sur `064-apres-semaine-200.png`) ; le lien passe maintenant sous le titre.

### Bugs
- **BUG-127** (mineure) : dans « Tout voir » et la liste de Nouvelle séance, une séance de minuit (heure inconnue, sans heure affichée) reste en tête du jour, avant les séances à heure connue, à l'inverse de l'accueil ; sa description lue dit « 0 h 00 ».

### Avis sur les choix à valider (porteur)
- Appui sur la ligne = plan : bon choix (cible unique ≥ 56 dp, même écran qu'une séance Intervals.icu enregistrée).
- Menu « ⋮ » pour « Caler les horaires », « Modifier », « Supprimer » : acceptable ; « Horaires » était un bouton visible (031/047), il demande maintenant deux appuis pour une séance qui n'est pas au héros. La pastille « Horaires à caler » le signale.
- **Rangée d'icônes des produits (031 CA1) supprimée** : c'est une fonction validée par le porteur qui disparaît de l'accueil (on ne voit plus quels produits sont prévus sans ouvrir le plan). À faire trancher explicitement.
- Profil d'intensité (026) gardé : il tient à 360 dp et à 200 % ; bon choix.
- Semaine vide : seul l'état vide du héros (« Rien de prévu. On planifie ? ») ; pas de bande vide : acceptable. Le message « aucune séance dans les 7 prochains jours » de l'accueil disparaît.

### À vérifier sur le S25
Appui sur chaque jour de la bande (cibles de 48 dp qui débordent d'environ 2 dp sur les voisines), défilement et contour (y compris aujourd'hui, clair et sombre), menu « ⋮ » d'une ligne avec gants, « lecture » d'une séance prête, « Tout voir », mode avion, clé effacée, police 200 %.

## Retour du porteur : logo Intervals.icu (développeur, 02/12/2026)
- « Je ne vois plus d'icône Intervals.icu dans l'accueil » : le logo (`IntervalsLogo`, CA8 du 022) revient à côté du mot « Intervals.icu » sur toute séance venue d'Intervals.icu : en-tête du bloc héros, lignes « Cette semaine » (séance Intervals.icu et séance de l'appli importée d'Intervals.icu), « Tout voir ». Rien sur une séance créée à la main ; la ligne « Connecter Intervals.icu » garde le sien. Décoratif (le mot reste lu), 20 dp (`FuelDimens.iconInBadge`), étiquette `HomeTestTags.INTERVALS_LOGO` (`IntervalsMark`, `HomeScreen.kt`). Au-delà de 130 % de police, le logo passe sous le détail pour que « Intervals.icu » ne soit jamais coupé (`HomeWeekQaTest` à 200 %).
- BUG-127, partie « Tout voir » : chaque jour est rangé comme l'accueil (heures connues d'abord, puis heures inconnues), et la lecture d'une séance à minuit pile ne dit plus « 0 h 00 » (le jour seul ; une séance sans heure garde « heure par défaut », BUG-033 R3). La lecture vient de `spokenWorkout`, partagée : elle vaut aussi pour la liste de Nouvelle séance ; son **ordre**, lui, reste celui reçu (`UpcomingDays(knownTimeFirst = false)`), à faire au 076.
- Tests : `HomeIntervalsLogoTest` (logo sur héros, lignes et « Tout voir » Intervals.icu, absent sur les séances manuelles ; ordre et lecture de « Tout voir »). Captures `064-apres-semaine-{clair,sombre,200}.png` régénérées.
- Second retour du porteur (« si on affiche le logo, pas la peine d'avoir la mention intervals.icu ») : le mot « Intervals.icu » est retiré du détail visible (bloc héros, lignes, « Tout voir ») ; le logo seul indique l'origine, toujours à côté du détail (plus de cas à part au-delà de 130 % : aucun mot n'est coupé, `HomeWeekQaTest` et `ThemeJTextOverflowQaTest` verts à 200 %). L'origine reste **lue** : « Séance Intervals.icu » dans la description des lignes Intervals.icu (`spokenWorkout`, aussi dans la liste de Nouvelle séance) et des lignes de l'appli (déjà là, CA8 du 022), description du logo dans le bloc héros. Chaîne `home_hero_subtitle_intervals` supprimée. Tests mis à jour (aucun retiré) : `HomeUpcomingScreenTest` (lecture exacte d'une ligne), `HomeWeekListTest` (sous-titre du héros sans le mot, logo lu « Séance Intervals.icu »).
- Troisième retour du porteur (la bande « Séances à venir » remplacée par « Cette semaine » : d'accord si les séances Intervals.icu y apparaissent avec un état clair) : une séance Intervals.icu récupérée et **pas encore enregistrée** porte la pastille neutre **« Pas encore planifiée »** (`upcoming_badge_not_planned`, `strings_home_week.xml`) sur les lignes « Cette semaine », « Tout voir » et dans le bloc héros ; « À compléter » la remplace s'il manque des champs ; l'étiquette de course (« Course B ») reste en plus. L'état est aussi lu dans la description de la ligne. Appui inchangé (calcul direct, puis enregistrement). Une fois enregistrée, la ligne de l'appli prend le relais (« À composer », puis « Horaires à caler », puis prête) ; une séance terminée garde « Terminée ». Tests : `HomeIntervalsLogoTest` (pastille présente, puis remplacée par « À composer » après enregistrement ; héros), `HomeUpcomingScreenTest` et `UpcomingDoneTest` mis à jour (pastilles attendues, lecture exacte).
