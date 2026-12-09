# Ticket 084-f — Natation : résultat, détail du calcul, conseils avant / après

- **Statut** : en revue
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-e ; maquettes 084-a (« résultat ») validées
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — note technique (b), décision D4

## Objectif
Afficher le résultat d'une séance de natation à partir du seul résultat du moteur (`intakesDuring`, conseils, avertissements, étapes), sans aucune règle de sport dans l'écran.

## Critères d'acceptation
- [x] CA1 — **Rien pendant** : quand `intakesDuring` est `None`, l'écran de résultat montre « Pendant : rien à prendre » et la raison (piscine, durée, pas de ravitaillement), **sans** jauges de glucides / eau / sodium ni bouton « Ravito » ; CA3, CA5 et CA6 du 084 (piscine 60 min, toute durée en piscine, eau libre sans ravitaillement).
- [x] CA2 — **Conseils avant / après** rendus depuis les codes du moteur, textes tutoyés : avant (repas ou collation riche en glucides 2–3 h avant ; grand verre d'eau au moins 2 h avant ; collation 30–60 g dans l'heure avant quand le moteur la prescrit, CA4 et CA7 du 084) ; après (bois selon ta soif ; conseil de récupération CAL-3 — 24–30 g de glucides dans les 15 min — puis ton repas habituel : décision PO 08/12, Q9). **Jamais** « bois beaucoup » ni volume d'eau chiffré après la séance (CA14 du 084, branche pesée retirée, Q7). Repas 2–3 h avant et verre d'eau affichés pour toutes les séances de natation ; collation 30–60 g à partir de 75 min (Q8).
- [x] CA2 bis — **Avertissement « eau chaude »** quand le moteur l'émet (CA21 du 084, Q11) ; texte proposé par le PO : « Eau chaude : ton corps évacue mal la chaleur, même en nageant. Ralentis et écoute les signes de surchauffe ; boire davantage ne t'en protège pas. » Affiché aussi pour une séance sans prise.
- [x] CA3 — Message « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur » quand le moteur l'émet (eau libre sans ravitaillement, CA6 du 084).
- [x] CA4 — **Eau libre avec ravitaillement** : cibles par heure (CA8, CA9 du 084) ; l'étape « Plafond » du détail affiche le plafond retenu **et son origine** (plafond de la natation, « intestin entraîné », ou plafond de la méthode — risque « double plafond » de l'ADR 013) ; plafond d'eau de 400 mL/h nommé quand il s'applique.
- [x] CA5 — **Détail du calcul** d'une séance de natation : sudation estimée d'après l'eau (température retenue ou « valeur par défaut », combinaison), présentée comme une « estimation moyenne d'après l'eau » (ni profil de sudation, ni intensité, ni poids : décision PO 08/12, Q6), jamais l'air ; pour une séance sans prise, seulement la durée, l'estimation de la perte et la perte de poids attendue (aucune étape de cible, voir note technique (b)).
- [x] CA6 — **Séance enregistrée** (historique, carte de l'accueil) : même affichage à partir du recalcul (`SessionTargets`) ; si seules les cibles enregistrées sont lisibles, des cibles toutes nulles valent « rien pendant ».
- [x] CA7 — Aucun texte ne parle de froid, d'hypothermie ni de désorientation comme d'un effet de la nutrition (CA10 du 084) : test sur les chaînes de la natation.
- [x] CA8 — Tests : modèle d'écran du résultat (`ResultScreenModel`) pour piscine 60 min / 2 h, eau libre sans ravitaillement 3 h, avec ravitaillement 1 h 15 et 3 h (avec et sans intestin entraîné) ; captures de contrôle ; vélo, course et trail inchangés (tests existants verts sans changement de valeur attendue).
- [x] CA9 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte. *(Vert en local le 09/12/2026 ; CI à constater sur la PR.)*

## Fichiers concernés
`app/.../feature/session/ResultScreens.kt`, `feature/session/EngineTexts.kt`, modèle d'écran du résultat, `feature/history/` (fiche d'une séance), carte de séance de l'accueil si elle affiche les cibles, ressources de chaînes ; tests `feature/session/`.

## Hors périmètre
Plan de ravito, horaires, séance en cours, carte accompagnateur (084-g). Pesée avant / après (Q7 : retirée du 084, décision PO 08/12 ; fiche pour tous les sports à valider par le porteur).

## Notes reportées par la revue + QA du 084-b (08/12/2026)
- **Conditions de l'air dans l'eau** : pour une sudation dans l'eau, `HydrationConditions.temperatureCelsius` / `relativeHumidityPercent` gardent les défauts des paramètres (20 °C, 50 %) **sans** hypothèse signalée, et le profil de sudation vaut le défaut s'il n'est pas saisi. L'écran du résultat (et la fiche d'une séance) ne doit **jamais** les afficher pour la natation : lire `conditions.water` (température de l'eau, combinaison) et les étapes `WATER_TEMPERATURE`, `WATER_SWEAT_RATE`, `WETSUIT_SWEAT_FLOOR`. Test à prévoir : aucune température de l'air ni humidité affichée pour une séance de natation.
- **Hypothèse `BODY_MASS_USED`** : texte inexact pour la natation (le poids n'entre pas dans la perte sudorale dans l'eau) ; voir la note du 084-c, à vérifier à l'écran.
- **Séance sans prise** : `ALLOWED_FLUID_DEFICIT` (perte d'eau tolérée) est retiré des étapes ; l'avertissement `EXPECTED_LOSS_ABOVE_TARGET` reste et se lit avec le seuil des paramètres (2 % du poids), pas avec cette étape.

## Notes reportées par la revue + QA du 084-c (08/12/2026)
- **Texte « plafonné »** : `cappedTextVariant` donne provisoirement à la natation la variante « course » (D), dont le texte dit « **à pied**, ton intestin tolère moins bien de forts apports » — faux en natation. Choisir ici une variante ou un texte propre (plafond 60 g/h, 90 g/h avec intestin entraîné au-delà de 2 h 30), sans comparer le sport en dur hors du `when` exhaustif.
- **Textes des conseils** (`strings_engine.xml`, `engine_advice_*`) et de l'avertissement « eau chaude » (`engine_warning_warm_water`) : rédigés par le développeur du 084-c, **à relire par le PO et le designer** avant affichage (par exemple « dans les 60 min avant » plutôt que « dans l'heure avant »).

## Notes reportées par la revue + QA du 084-e (08/12/2026)
- **Bandeau météo de `ResultSource`** (`feature/session/IntervalsResult.kt`, `ResultSourceBanners`) : pour une séance venue d'Intervals.icu (possible dès le 084-h), il écrit « météo inconnue » avec la température et l'humidité de l'air par défaut (`conditions.temperatureCelsius`, `relativeHumidityPercent`, source `NONE`). Pour un sport d'eau (`Sport.waterVenues` non vide), ce bandeau ne doit pas parler de l'air : ne garder que la ligne de la source (ou la remplacer par l'eau retenue). Test à prévoir avec une séance de natation d'origine Intervals.icu.

## Réalisation (développeur, 09/12/2026)
Branche `feature/084-f-natation-resultat` (depuis `develop`, qui contient 084-b à 084-e). Travail commencé le 08/12, mis en pause à la demande du porteur (tests pas encore compilés), repris et terminé le 09/12. Natation toujours masquée (D6) ; aucune règle de sport dans l'écran : tout vient du résultat du moteur, des règles du sport (`SportRules`) et du catalogue (`WaterVenue.feedSupportPossible`).

**Modèle d'écran** (`feature/session/ResultScreenModel.kt`)
- `nothingDuring` (`intakesDuring` = `None`), `nothingDuringReason` (piscine, eau libre sans ravitaillement, séance trop courte, sport), `showsZeroTargets` (ligne « 0 g glucides · 0 mL eau · 0 mg sodium » en piscine), `primaryAction(…, calculation)` : jamais « Composer le ravito » sans prise, « Modifier » seul (`EditOnly`) une fois enregistrée.
- `beforeRows` / `afterRows` : conseils du moteur, récupération CAL-3 (24 à 30 g dans les 15 min) placée avant « Ton repas habituel » (Q9).
- `cappedCaption` (« plafonné à N g/h » sous le total) et `carbCapOrigin` : plafond du sport, relevé par « intestin entraîné », coché sans effet, ou plafond de la méthode plus bas (double plafond, ADR 013), lu via `SportRules.carbSoftCapFor` avec les entrées du calcul.
- Détail : pas de section des glucides sans prise ; étapes de la sudation dans l'eau (`WATER_TEMPERATURE`, `WATER_SWEAT_RATE`, `WETSUIT_SWEAT_FLOOR`, `BODY_MASS`) regroupées dans « Perte de sueur estimée » avec la note « Estimation moyenne d'après l'eau : … » ; ligne « Plafond d'eau du sport » (appliqué / non atteint ici) ; `methodTexts` (méthode d'après l'eau ; sans prise, `SWEAT_IN_WATER` : l'estimation seule, sans la phrase sur l'eau conseillée) ; `showsAirConditions` faux pour une sudation dans l'eau.
- `cappedTextVariant` : variante `SWIMMING` et son texte propre (la variante « course » disait « à pied »).

**Écran** : `ResultAdviceTexts.kt`, `ResultAdviceViews.kt` (bloc « Rien à prendre », listes Avant / Après), branchés dans `ResultScreens.kt` (en-tête avec le lieu et la ligne d'eau, avertissements eau chaude et accompagnateur, conseil « Calculé d'après l'eau », détail, méthode) ; `IntervalsResult.kt` : bouton « Modifier » seul, et plus de météo de l'air dans le bandeau d'une séance d'eau venue d'Intervals.icu (note de la revue du 084-e).

**Séance enregistrée (CA6)** : `domain/SavedSessionIntakes.nothingDuring` (calcul refait avec les paramètres enregistrés quand il retrouve les cibles enregistrées, sinon cibles enregistrées toutes nulles) pour la carte de l'accueil (« Rien à prendre pendant » à la place des trois besoins) et la fiche de l'historique (même phrase à la place de « pas de plan ») ; `SessionTargets.nothingDuring` (« Composer le ravito ») applique la même règle, tolérances et test des cibles nulles repris de `SavedSessionIntakes`. La règle est dans `domain/` parce que `feature/home` et `feature/history` ne peuvent pas importer `feature/fueling` (ADR 011, `PackageDependencyGuardTest`) ; un test vérifie que les deux réponses sont toujours égales.

**Hors du périmètre annoncé, à valider en revue** : `SessionForm.toRequest` transmet « intestin entraîné » aussi à un sport dont les règles ont un plafond « intestin entraîné » (`trainedGutCarbSoftCapGramsPerHour` non nul : la natation seule). Sans cela, le plafond de 90 g/h au-delà de 2 h 30 n'était jamais atteint depuis l'appli. Course et trail n'ont pas ce plafond : ils ne l'envoient toujours pas (`SwimmingTrainedGutTest`, `TrainedGutTest` inchangé et vert).

**Chaînes** : `res/values/strings_result_swimming.xml` (nouveau), `engine_warning_capped_at_soft_cap_swimming` (`strings_engine.xml`). Espaces insécables entre nombre et unité (`NumberUnitSpaceGuardTest`). **Textes rédigés par le développeur, à faire relire par le PO** : raisons de « rien pendant » (piscine, eau libre sans ravitaillement, séance courte, sport), ligne des zéros, « plafonné à N g/h », ligne d'eau de l'en-tête et « Calculé d'après l'eau », moments et actions des listes Avant / Après, origines du plafond, « Plafond d'eau du sport » (appliqué / non atteint ici), `method_nothing_during`, `method_hydration_in_water`, `method_sweat_in_water`, texte « plafonné » de la natation, « Rien à prendre pendant » (accueil, historique).

**Tests** (aucun test existant modifié ; corpus `golden/engine-v7` et `engine-v8` intacts ; `:engine` non touché)
- `SwimmingResultModelTest` (12) : piscine 60 min et 2 h, eau libre sans ravitaillement 3 h, avec ravitaillement 1 h 15 (trop courte) et 3 h avec et sans intestin entraîné, plafond de méthode, sudation dans l'eau, plafond d'eau de 400 mL/h, détail sans prise, vélo / course / trail inchangés.
- `SwimmingResultTextsTest` (7) : listes Avant / Après, raisons, accompagnateur, eau chaude (texte du PO), eau retenue (« 18 à 24 °C » lié à la table du moteur), texte plafonné et origines, aucun mot sur le froid / l'hypothermie / la désorientation (CA7), après la séance ni « beaucoup » ni volume chiffré.
- `SwimmingResultScreenTest` (8, Robolectric) : écrans piscine, enregistrée (« Modifier » seul), eau libre sans ravitaillement 3 h et 2 h, avec ravitaillement 3 h, séance Intervals.icu sans météo de l'air, détails sans et avec prise ; jamais d'humidité ni de météo de l'air.
- `fueling/SwimmingSessionTargetsTest` (5, accord `SessionTargets` / `SavedSessionIntakes` à chaque cas), `SwimmingTrainedGutTest` (2), `SwimmingResultCaptureTest` (7, `FUEL_CAPTURES_DIR`).

**Comment tester** : `./gradlew :app:testDebugUnitTest --tests '*SwimmingResult*' --tests '*SwimmingSessionTargets*' --tests '*SwimmingTrainedGut*'` ; captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests '*SwimmingResultCaptureTest' --rerun` (56 images `084-f-*.png` : piscine, piscine enregistrée, détail piscine, eau libre sans ravitaillement 1 h 15, 2 h 30 en eau chaude, avec ravitaillement 3 h et son détail ; clair / sombre, 100 / 200 %, haut / bas). Rien à vérifier sur téléphone : la natation reste masquée.

**Résultats** : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` vert (app 2 403 tests dont 176 ignorés, data 204 dont 1 ignoré, engine 611, network 143, 0 échec) ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` vert. Détail : `docs/tests.md` § 129.

**À signaler en revue**
- Le bloc « À l'arrêt, toutes les 30 min » de la maquette n'est pas fait : il dépend de l'échéancier (084-g).
- Avertissements de santé placés avant le bloc « Pendant » (règle BUG-117), comme pour les autres sports.
- Hypothèses du moteur affichées telles quelles dans le détail : « Sans capteur de puissance, la cible est une estimation… » (aussi sans prise, et peu parlant en natation) et `engine_assumption_body_mass_used_in_water` (« Ton poids est utilisé pour la perte d'eau tolérée et la perte de poids attendue ») alors que, sans prise, la perte d'eau tolérée n'est plus calculée (note du 084-b). Textes et classement du moteur (084-b / 084-c), non modifiés ici.
- Paragraphe de méthode `method_perceived` d'une séance de natation avec ravitaillement : il cite le plafond de 90 g/h et le trail (texte commun de la course et du trail), alors que la natation plafonne à 60 g/h (90 g/h avec intestin entraîné au-delà de 2 h 30).
- Le bloc « Rien à prendre » porte l'icône du sport : celle de la natation est encore provisoire (ressemble à un haltère, reportée au 084-j par la revue du 084-e).

Historique : la section « Reprise » du 08/12 (pause) est résumée ici ; les échecs de tests qu'elle listait (paramètre `level`, espaces insécables, cas plafonné au niveau Seuil, plafond de méthode) sont corrigés dans les tests ; à la reprise, deux garde-fous ont aussi demandé des corrections de production (insécables dans les chaînes, dépendance `feature/home` et `feature/history` → `feature/fueling` remplacée par `domain/SavedSessionIntakes`).
