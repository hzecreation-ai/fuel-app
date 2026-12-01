# Ticket 063 — Accueil J (1/2) : titre en phrase et bloc héros de la prochaine séance

- **Statut** : à faire
- **Taille** : L (le plus gros écran ; découpé en deux tickets, celui-ci porte le haut de l'accueil)
- **Dépendances** : 058, 059, 062
- **Réf.** : ticket 024 (Q3 : titre en phrase retenu) ; `docs/design/024-j-specs.md` §2 (`HomeHeadline`, `HeroBlock`, `NutrientBadge`, `StatusPill`, `ActionPair`), §3.2 ; planche 1 écrans 1 et 4 ; tickets 015, 022, 023, 025, 040, 043, 045, 047
- **Parallélisme** : en même temps que 065, 066, 067 (fichiers distincts). 064 attend ce ticket (mêmes fichiers).

## Objectif
L'accueil dit d'abord la prochaine séance : un titre en phrase (« Demain à 08:30, tu roules 2 h 30. ») puis un bloc héros avec le nom, le compte à rebours, les trois besoins dans leurs formes, l'état des étapes et l'action de la prochaine étape.

## Périmètre
- `feature/home/HomeHeadlineModel.kt` (nouveau, **pur**, testé en JVM) : choisit la séance la plus proche et compose le titre.
  - Règles proposées (à confirmer par le PO au démarrage, réponse notée ici) : candidates = séances prévues de l'appli **et** séances Intervals.icu à venir non enregistrées, hors séances terminées ; la plus proche par heure de départ ; séance en cours prioritaire.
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

## Captures et validation du porteur
- Captures avant / après, clair et sombre, 100 % et 200 % : accueil avec séance prête, ravito à faire, horaires à faire, séance Intervals.icu non enregistrée, séance en cours, aucune séance → `docs/captures/063-*.png` (`HomeCaptureTest`, `HomeRedesignCaptureTest` à compléter).
- Installation sur le S25 ; accord du porteur noté ici avant le merge.
