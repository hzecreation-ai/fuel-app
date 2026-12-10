# Ticket 063 — Accueil J (1/2) : titre en phrase et bloc héros de la prochaine séance

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA favorables (02/12/2026), en attente du S25 et de l'accord du porteur
- **Taille** : L (le plus gros écran ; découpé en deux tickets, celui-ci porte le haut de l'accueil)
- **Dépendances** : 058, 059, 062
- **Réf.** : ticket 024 (Q3 : titre en phrase retenu) ; `docs/design/024-j-specs.md` §2 (`HomeHeadline`, `HeroBlock`, `NutrientBadge`, `StatusPill`, `ActionPair`), §3.2 ; planche 1 écrans 1 et 4 ; tickets 015, 022, 023, 025, 040, 043, 045, 047
- **Parallélisme** : en même temps que 065, 066, 067 (fichiers distincts). 064 attend ce ticket (mêmes fichiers).

## Objectif
L'accueil dit d'abord la prochaine séance : un titre en phrase (« Demain à 08:30, tu roules 2 h 30. ») puis un bloc héros avec le nom, le compte à rebours, les trois besoins dans leurs formes, l'état des étapes et l'action de la prochaine étape.

## Périmètre
- `feature/home/HomeHeadlineModel.kt` (nouveau, **pur**, testé en JVM) : choisit la séance la plus proche et compose le titre.
  - Règles proposées (**tranchées par le PO le 01/12/2026 : la section « Décisions du PO » fait foi**) : candidates = séances prévues de l'appli **et** séances Intervals.icu à venir non enregistrées, hors séances terminées ; la plus proche par heure de départ ; séance en cours prioritaire.
  - Verbe par sport : vélo « tu roules », course à pied et trail « tu cours », sinon « tu t'entraînes ». Jour : « Aujourd'hui », « Demain », sinon le jour de la semaine (« Samedi »), au-delà de 6 jours la date. Deux séances le même jour : la plus proche, puis « + 1 autre séance » en 2e ligne (proposition).
  - Variantes : séance en cours, aucune séance (« Rien de prévu. »), chargement.
- `feature/home/HomeHeadline.kt`, `feature/home/HeroBlock.kt` (nouveaux) : titre `displaySmall` (1re ligne `accentText`), réduction automatique jusqu'à 24 sp puis 3 à 4 lignes ; bloc héros = `SegmentedItem` héros + 3 `NutrientBadge` + `StatusPill` d'étapes + `ActionPair` en base.
- **Paire selon l'étape** (logique du 047 inchangée) : ravito à faire → « Modifier » + « Composer le ravito » (`Ravito`) ; horaires à faire → « Voir le plan » + « Caler les horaires » ; tout prêt → « Voir le plan · n prises » + « Démarrer ». « Modifier la séance » et « Supprimer » : menu « ⋮ » du bloc (confirmation de suppression inchangée, 023). Séance Intervals.icu non enregistrée : action principale = ouverture actuelle de la vignette (calcul direct, 022).
- Séance en cours : le bloc devient un bandeau ambre « Séance en cours · 1:12 » + « Reprendre » (remplace la carte du 015).
- `HomeScreen.kt`, `PlannedStepButtons.kt`, `CardButtonLayout.kt`, `PlannedSessionSteps.kt`, `PlannedSessionStart.kt`, `PlanPreview.kt` : adoption ; `CardButtonLayout` retiré s'il n'a plus d'usage (avec ses tests, raison notée).
- Textes nouveaux dans `res/values/strings_home_j.xml`. Retrait des exceptions de `PlanPreview.kt` dans le garde-fou 061.

## Hors périmètre
Bande de la semaine, liste « à venir », modèles, états vide / erreur / chargement de la liste, écran « Tout voir » (064).

## Critères d'acceptation
- [ ] CA1 : le titre donne le jour, l'heure, le sport et la durée de la séance la plus proche (tests JVM de `HomeHeadlineModel` : aujourd'hui, demain, jour de la semaine, date lointaine, chaque sport, sport inconnu, deux séances le même jour, séance en cours, aucune séance ; minuit et changement d'heure).
- [ ] CA2 : chaque besoin (glucides g/h, eau mL/h, sodium mg/h) est dans la forme de son nutriment, avec le mot dessous ; unité plus petite que le chiffre.
- [ ] CA3 : l'action principale est celle de la prochaine étape (tests Compose pour les trois étapes, logique du 047 inchangée : ses tests passent).
- [ ] CA4 : « Modifier la séance » et « Supprimer » restent accessibles (menu « ⋮ », cible 48 dp, libellés) ; la suppression demande toujours confirmation.
- [ ] CA5 : séance en cours : bandeau ambre avec la durée écoulée et « Reprendre » qui ouvre la séance en cours.
- [ ] CA6 : toutes les cibles ≥ 48 dp ; rendu vérifié en clair et en sombre, à 100 % et 200 % (titre réduit puis sur plusieurs lignes, badges en lignes).
- [ ] CA7 : aucun ViewModel ni dépôt modifié (sauf exposition d'une donnée déjà calculée) ; garde-fou 061 vert sans exception pour les fichiers repris.

## Tests existants impactés
- `R.string.home_title` (« Bienvenue ! … ») disparaît : environ 15 recherches dans 6 fichiers (`FuelAppTest`, `OnboardingFlowTest`, `TabStackQaTest`, `ProductDuplicateNavigationTest`, `HomeAddButtonVisibility*`) s'en servent comme repère « on est sur l'accueil ». Remplacement par une étiquette de test stable sur le titre (`HomeTestTags.HEADLINE`), permise par ADR 009 J5.
- Tests de la carte de séance prévue et de démarrage (`HomePlannedCard*`, `PlannedSessionStart*`, `HomeStartFlowQaTest`, `HomeLiveCard*`, `PlannedStepButtonsTest`) : les libellés renommés par J (« Composer le ravito », « Caler les horaires », « Voir le plan », « Démarrer », « Reprendre ») sont listés ici et les tests mis à jour dans la PR ; les descriptions d'accessibilité existantes sont gardées quand c'est possible.

## Décisions du PO (01/12/2026)
Décision déléguée par le porteur (question 3 des spécifications J, partie « règles du titre »). Elle remplace les « règles proposées » du périmètre. Tout est calculé dans `HomeHeadlineModel` (pur, horloge et fuseau injectés).

**D1 — Séances candidates au bloc héros**
1. Séance **en cours ou en pause** (statut `RUNNING` / `PAUSED`) : toujours prioritaire, quelle que soit l'heure des autres.
2. Sinon, parmi :
   - les séances de l'appli au statut `PLANNED` affichées par l'accueil (départ depuis le début du jour courant, règle actuelle du `HomeViewModel`) ;
   - les séances Intervals.icu de la dernière liste reçue **non liées** à une séance de l'appli (`savedSessionId == null`) et **avec une date de départ** (`start != null`). Une séance Intervals.icu déjà enregistrée est représentée par la séance de l'appli (pas de doublon) ; une séance terminée n'est jamais candidate.
3. On retient la candidate de départ le plus tôt **dont la fin prévue n'est pas passée** (départ + durée > maintenant). Durée inconnue (Intervals.icu) : fin prévue = départ + 60 min.
4. Égalité d'heure de départ : la séance de l'appli passe avant celle d'Intervals.icu (elle est déjà préparée) ; entre deux séances de l'appli, la plus petite id.
5. Le choix se fait d'abord sur les séances de l'appli ; quand la liste Intervals.icu arrive, le bloc peut changer **une fois** si une séance Intervals.icu est plus proche (accepté). Hors ligne ou en erreur : dernière liste connue, sinon séances de l'appli seules. Variante « chargement » du titre seulement si aucune séance de l'appli n'est candidate et que la première liste Intervals.icu est en cours.

**D2 — Cas particuliers**
- **Séance du jour en retard** (départ passé, fin prévue pas encore passée, non démarrée) : elle reste au héros, titre normal (« Aujourd'hui à 08:30, … ») ; à la place du compte à rebours : « Prévue il y a 25 min » (fait, sans reproche). « Démarrer » reste possible (règle 040 inchangée).
- **Séance du jour dont la fin prévue est passée sans démarrage** : n'est plus au héros (le sportif a sans doute roulé sans l'appli ou renoncé) ; elle reste dans la liste de l'accueil jusqu'à minuit (règle actuelle), puis passe dans l'historique en « Pas démarrée » (053). Une séance « Pas démarrée » d'un jour passé n'est **jamais** au héros.
- **Aucune candidate** : variante « aucune séance » : titre « Rien de prévu. » + `EmptyState` du §3.2 (« Rien de prévu. On planifie ? »). Cela vaut aussi s'il reste une séance du jour dont la fin prévue est passée (elle reste visible dans la liste dessous).
- **Deux séances ou plus le même jour que la séance du héros** : le héros montre la plus proche (D1) ; le titre n'en parle pas ; une ligne `bodyMedium` sous le titre dit « Et 1 autre séance aujourd'hui » / « Et 2 autres séances demain » / « Et 1 autre séance samedi » (on compte les candidates du même jour calendaire, hors séance du héros et hors séances dont la fin est passée). Pas de ligne si le héros est une séance en cours.

**D3 — Titre en phrase** (2 lignes : ligne 1 en `accentText` = quand, ligne 2 = quoi et durée)
| Cas | Ligne 1 | Ligne 2 |
|---|---|---|
| Aujourd'hui | « Aujourd'hui à 08:30, » | « tu roules 2 h 30. » |
| Demain | « Demain à 08:30, » | idem |
| J+2 à J+6 | « Samedi à 08:30, » | idem |
| J+7 et au-delà | « Lundi 15 déc. à 08:30, » | idem |
| Heure inconnue (Intervals.icu, `startTimeDefaulted`) | « Demain, » | idem |
| Durée inconnue | idem | « tu roules. » |
| Séance en cours | « En ce moment, » | « tu roules depuis 1 h 12. » |
| Séance en pause | « En pause, » | « après 1 h 12 de séance. » |
| Aucune séance | « Rien de prévu. » (une ligne) | — |

- **Verbe par sport** : `CYCLING` → « tu roules » ; `RUNNING` → « tu cours » ; `TRAIL` → « tu cours … en trail » (« tu cours 3 h 00 en trail. », pour que le titre dise le sport, CA1) ; sport inconnu (`sport == null` d'Intervals.icu) → « tu t'entraînes ». « tu nages » n'est pas utilisé tant que la natation n'existe pas dans `Sport`.
- Jours comptés en **jours calendaires** dans le fuseau de l'horloge (pas en tranches de 24 h) : correct à minuit et au changement d'heure. Heure au format 24 h « 08:30 » ; jour de la semaine en minuscule après « Et 1 autre séance » et avec majuscule en tête de titre ; date « Lundi 15 déc. » (même format que `DayHeader`).
- Durée : format existant `SessionFormat.duration` (« 45 min », « 2 h 30 ») ; durée écoulée de la séance en cours hors pauses.
- Pas de point d'exclamation, pas de jugement, tutoiement.

**Critères de recette ajoutés** (complètent CA1, tests JVM de `HomeHeadlineModel`) :
- [ ] R1 : une séance en cours l'emporte sur une séance prévue plus tôt dans la journée.
- [ ] R2 : à heure égale, une séance de l'appli l'emporte sur une séance Intervals.icu ; une séance Intervals.icu déjà enregistrée n'est jamais au héros en double.
- [ ] R3 : séance du jour à 08:30 de 2 h, maintenant 09:00 → au héros, « Prévue il y a 30 min » ; maintenant 10:31 → pas au héros (la suivante, ou « Rien de prévu. »).
- [ ] R4 : deux séances demain → héros = la plus tôt, ligne « Et 1 autre séance demain ».
- [ ] R5 : un trail donne « tu cours … en trail. », un sport inconnu « tu t'entraînes … ».
- [ ] R6 : 23:59 → 00:01 : « Demain » devient « Aujourd'hui » ; nuit du changement d'heure : le jour reste juste.

## Captures et validation du porteur
- Captures avant / après, clair et sombre, 100 % et 200 % : accueil avec séance prête, ravito à faire, horaires à faire, séance Intervals.icu non enregistrée, séance en cours, aucune séance → `docs/captures/063-*.png` (`HomeCaptureTest`, `HomeRedesignCaptureTest` à compléter).
- Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)

### Fait
- `feature/home/HomeHeadlineModel.kt` (nouveau, pur) : choix de la séance du héros selon D1 et D2 (séance en cours prioritaire ; séances `PLANNED` de l'appli et séances Intervals.icu non liées, datées, non terminées ; fin prévue pas passée, durée inconnue = 60 min ; jamais un jour passé ; à heure égale l'appli puis la plus petite id ; « chargement » seulement si aucune séance de l'appli n'est candidate et que la première liste Intervals.icu arrive), titre structuré selon D3 (jours calendaires dans le fuseau de l'horloge, heure inconnue, durée inconnue, en cours / en pause hors pauses), compte à rebours ou retard, nombre d'autres séances du même jour.
- `feature/home/HomeHeadline.kt` (nouveau) : titre en `displaySmall` (ligne 1 en `accentText`), réduit par paliers jusqu'à 24 sp tant qu'il ne tient pas en 2 lignes sans mot coupé, puis sur plusieurs lignes au plancher ; ligne « Et 1 autre séance demain » en `bodyMedium`. Étiquette de test stable `HomeTestTags.HEADLINE`, titre de l'écran (`heading`).
- `feature/home/HeroBlock.kt` (nouveau) : bloc héros (en-tête sport + nom + « Vélo · dans 21 h 12 », menu « ⋮ » 48 dp avec « Modifier la séance » et « Supprimer » — confirmation inchangée —, trois `NutrientBadge` 92 dp en ligne, ou en lignes au-delà de 130 % de police, `StatusPill` des étapes, `ActionPair` en base selon l'étape du 047) ; séance Intervals.icu non enregistrée (action principale = ouverture de la vignette, aucun résultat de calcul affiché, 022 CA2) ; bandeau ambre « Séance en cours · 1:12 » + « Reprendre » ; état vide « Rien de prévu. On planifie ? » + « Nouvelle séance » ; blocs fantômes au chargement.
- `HomeScreen.kt` : titre et héros en tête, l'heure avance à chaque minute pleine tant que l'accueil est affiché (`produceState`, comme `LiveSessionRoute`), nouveaux paramètres `clock` et `onNewSession` (valeurs par défaut) ; la séance du héros n'est plus répétée dans la liste ; carte « Séance en cours » du 015 retirée (remplacée par le bandeau) ; `PlannedSession.intakeCount` (« Voir le plan · 6 prises ») renseigné par `HomeViewModel` à partir des prises **déjà lues** avec la séance (exposition d'une donnée déjà calculée, CA7) ; résumé de séance factorisé (`plannedSummary`).
- `PlanPreview.kt` : plus de taille de texte en dur (styles du thème, `FuelDimens`, `FuelShapes`) ; exception retirée du garde-fou 061.
- Kit (petites modifications + tests `KitHomeHeroTest`) : `ActionPair` accepte `primaryDescription` / `secondaryDescription` (lecture « Démarrer la séance : … ») ; `SegmentedBlock` (surface libre d'un groupe connecté, `SegmentTone.Card` / `Ravito`).
- `ui/FuelApp.kt` : appel de l'accueil (`onNewSession`) et titre de l'onglet Accueil sur `tab_home` (champ `titleRes` non lu) puisque `home_title` disparaît.
- Textes : `res/values/strings_home_j.xml` (tutoiement, espaces insécables dans les durées) ; icône `ic_more_vert.xml` (dessin original).

### Libellés renommés ou retirés (tests mis à jour dans la PR)
- `home_title` (« Bienvenue ! … ») supprimé : les tests repèrent l'accueil par `HomeTestTags.HEADLINE` (`waitForHome()` dans `HomeTestWaits.kt`) : `FuelAppTest`, `OnboardingFlowTest`, `NavigationShellQaTest`, `ProductDuplicateNavigationTest`, `TabStackQaTest`.
- Séance en cours : « Séance en cours » / « En cours · nom » / « En pause · nom » / « Ouvrir la séance » → « Séance en cours · 1:12 » / « Séance en pause · 1:12 » + nom dessous + « Reprendre » ; la description « Ouvrir la séance en cours : nom » est gardée. Tests : `HomeLiveCardTest`, `HomeStartFlowQaTest`. Les anciennes chaînes `home_live_title`, `home_live_running`, `home_live_paused`, `home_live_open` restent dans `strings_live.xml` (fichier du 067), inutilisées : à retirer au 080.
- Séance du héros : « Ravito » / « Horaires » / icône « lecture » → « Composer le ravito », « Caler les horaires », « Voir le plan », « Démarrer » (description « Démarrer la séance : … » gardée). `AccessibilityAuditTest` passe par « Voir le plan », puis par « Horaires des prises » de l'écran du plan.
- Aucun test retiré.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.*"` (dont `HomeHeadlineModelTest` : 20 cas CA1, R1 à R6, minuit, changements d'heure de mars et d'octobre ; `HeadlineFitTest` ; `HomeHeroBlockTest` : CA1 à CA4, Intervals.icu, état vide, autre séance) et `--tests "app.fuel.ui.components.KitHomeHeroTest"`.
- Suite complète verte le 02/12/2026 : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu> ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.HomeHeroCaptureTest"` → `docs/captures/063-apres-{prete,ravito,horaires,intervals,en-cours,vide}-{clair,sombre,200}.png` ; avant (sans le ticket) : `063-avant-*.png`, mêmes données, 360 × 780 dp.
- Sur le S25 : accueil sans séance, avec une séance demain (ravito à faire, puis horaires, puis prête), menu « ⋮ » (modifier, supprimer avec confirmation), séance démarrée puis retour à l'accueil (« Reprendre »).

### Hypothèses (à valider en revue / par le PO)
- Les autres séances prévues gardent leur carte actuelle sous le héros jusqu'au 064 (liste « à venir ») : `PlannedStepButtons.kt` et `CardButtonLayout.kt` sont donc **conservés** (encore utilisés par ces cartes) ; la vignette Intervals.icu de la séance du héros reste aussi dans le bandeau des vignettes (064).
- Compte à rebours : « dans 45 min », « dans 21 h 12 » jusqu'à J+1, « dans 3 jours » à partir de J+2 ; départ à la minute même : « C'est l'heure ». Titre de chargement : « On cherche ta prochaine séance… ».
- Pastilles : « Ravito à composer » (ambre), « Ravito prêt » / « Horaires prêts » (vert), « Horaires à caler » (neutre), « Horaires à recalculer » (jaune, 023). Les trois badges sont tonals, comme sur la planche.
- Séance Intervals.icu non enregistrée : pas de badges (aucun calcul affiché sur l'accueil, 022 CA2), action « Calculer les besoins », ou « Compléter la séance » avec la pastille « À compléter » si des champs manquent.
- Le résumé lu avec les actions garde le fuseau du téléphone (comme avant) ; le titre suit le fuseau de l'horloge injectée (le même en production).
- `KitCatalog.kt` : correctif `ic_session` repris d'`integration/024-etape2` (803f48a).

## Revue + QA (02/12/2026)

**Verdict : favorable**, sous réserve de la décision du PO sur BUG-115 (mineur, peut suivre après la fusion) et de la consigne de fusion avec le 065 ci-dessous. Détail : `docs/tests.md` §56.

### Revue
- Conforme aux décisions du PO D1 à D3 : candidates, priorité de la séance en cours, fin prévue (durée inconnue = 60 min), égalité (appli puis plus petite id), jours calendaires dans le fuseau de l'horloge, verbes par sport (dont « en trail » et « tu t'entraînes »), « Prévue il y a… », « Rien de prévu. », « Et 1 autre séance demain » (hors héros, hors fins passées, pas pendant une séance en cours). Modèle pur, horloge et fuseau injectés.
- `HomeViewModel` : une seule ligne (`intakeCount` = nombre de prises déjà lues avec la séance) : exposition d'une donnée déjà calculée, aucune requête de plus, aucun effet de bord. Aucun dépôt touché (CA7).
- `ui/FuelApp.kt` : minimal (titre de l'onglet Accueil sur `tab_home`, champ jamais lu ; `onNewSession` de l'état vide).
- Kit : `ActionPair` (descriptions facultatives) et `SegmentedBlock` + `SegmentTone` réutilisent `SegmentSurface` (pas de composant en double dans cette PR). Aucune valeur visuelle en dur dans les nouveaux fichiers ; exception `PlanPreview.kt` retirée du garde-fou 061.
- Retrait de `home_title` et de la carte « séance en cours » : tests mis à jour sur des repères stables, comportements conservés (reprise, démarrage 040, suppression avec confirmation 023, séance Intervals.icu non enregistrée = calcul direct 022). Aucun test retiré.
- Principe « prescrire, pas contrôler » respecté (« 6 prises » = prises prévues, rien n'est vérifié ni jugé). Tutoiement, pas de point d'exclamation.
- Hypothèses du développeur : acceptables. À noter pour le PO : le compte à rebours reste en heures pour toute séance de demain (J+1), jusqu'à près de 48 h (« dans 47 h 10 » à 00:10 pour le lendemain 23:20) ; il ne passe en jours qu'à J+2.
- Lint : 4 `UnusedResources` nouvelles (`home_live_*` dans `strings_live.xml`, fichier du 067), à retirer au 080 comme prévu.

### Fusion avec le 065 (PR #81) — à faire par qui fusionne en second
Les deux PR ajoutent `SegmentedBlock` dans `ui/components/SegmentedGroup.kt` à des endroits différents : **git fusionne sans conflit** et le fichier contient alors **deux** `SegmentedBlock` (surcharges, la fusion compile). La version du 063 (`position, modifier, hero, tone = SegmentTone.Card, content`) est un sur-ensemble compatible : avec `tone = Card` elle produit exactement la surface du 065 (`container = null`). Les 3 appels du 065 (`IntervalsResult.kt`, `ResultScreens.kt`, `KitResultAdditionsTest`) compilent tels quels avec elle. **Supprimer la version du 065** (vers la ligne 152) après la fusion. Vérifié par fusion d'essai annulée.

### QA
- Critères : CA1 à CA5, CA7 vérifiés (tests du développeur + `HomeHeadlineModelQaTest` et `HomeHeroQaTest` ajoutés). CA6 : vérifié sous Robolectric (rendu natif, 360 dp, 100 % et 200 %, clair et sombre, 7 variantes : aucun mot coupé, aucun texte rogné, cibles ≥ 48 dp, contrastes AA) ; rendu sur le S25 à faire.
- R1 à R6 : OK.
- Bug : **BUG-115** (séance Intervals.icu sans heure : compte à rebours et « Prévue il y a… » calculés sur 09:00 par défaut, sortie du héros à 10:00 ; mineur, décision du PO).
- Suite complète verte : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` (appli 1 300 tests, 69 ignorés ; données 158 ; moteur 439 ; 0 échec).
- Reste sur le S25 : bloc héros et bandeau ambre en plein soleil, compte à rebours qui avance écran ouvert, menu « ⋮ » au doigt, « Reprendre » après une vraie séance ; accord du porteur à noter ici.
