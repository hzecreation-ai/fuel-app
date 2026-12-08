# Ticket 084-e — Natation : saisie d'une séance

- **Statut** : en revue (développeur, 08/12/2026) — branche `feature/084-e-natation-saisie`
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-a (maquette « saisie » validée), 084-d ; réponse du PO à la question 10 (niveaux d'intensité) et 12 (bornes de température) — **répondues le 08/12/2026** (CA2, CA3)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décisions D1, D2, D6

## Objectif
Permettre de saisir, modifier et replanifier une séance de natation selon la maquette validée. La natation reste masquée dans les listes de choix (D6) : les tests ouvrent le formulaire avec le sport fixé ; elle devient choisissable au 084-j.

## Critères d'acceptation
- [x] CA1 — Sport « Natation » : choix **piscine / eau libre** (lu dans `Sport.waterVenues`, sans comparaison de sport) ; en eau libre seulement, l'interrupteur « Ravitaillement prévu » (faux par défaut) ; en piscine, aucun champ de ravitaillement.
- [x] CA2 — Conditions : **pas** de bloc météo de l'air ni de recherche de position pour un sport d'eau ; réglage **facultatif** de la température de l'eau et de la combinaison, replié par défaut, avec la valeur par défaut affichée (18–24 °C, sans combinaison) (CA12 du 084) ; températures acceptées **0 à 40 °C** (décision PO 08/12, Q12), saisie hors bornes refusée avec le texte de l'erreur du moteur.
- [x] CA3 — Intensité au **ressenti seul** (CA15 du 084) : **les 5 niveaux nommés (Très facile à Course) et le RPE 1–10, exactement comme en course à pied** (décision PO 08/12, Q10) ; aucun champ de puissance (`supportsPower = false`), ni FC, ni allure aux 100 m.
- [x] CA4 — `SessionForm.toRequest()` remplit `waterVenue`, `waterTemperatureCelsius`, `wetsuit`, `feedSupport` (faux en piscine) ; `fieldIssues` couvre les champs nouveaux. Changer de sport vide les champs d'eau (et un sport d'eau vide la météo de l'air).
- [x] CA5 — **Modification** d'une séance enregistrée (ticket 023, `SessionEditing`) et **replanification** (053, `SessionReplanner`) : champs d'eau relus depuis les colonnes (084-d) et conservés ; pré-calcul de l'accueil (`SessionPrecalculator`) sans erreur pour une séance de natation.
- [x] CA6 — Accessibilité minimale : libellés (sémantique) du choix piscine / eau libre, de l'interrupteur et du réglage d'eau ; cibles ≥ 48 dp. Textes tutoyés.
- [x] CA7 — Tests : `SessionForm` (piscine, eau libre avec et sans ravitaillement, température absente / saisie / hors bornes, combinaison) ; ViewModel de saisie avec une séance de natation ; capture d'écran de contrôle des deux variantes ; aucun test existant des trois autres sports modifié.
- [x] CA8 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
`app/.../domain/SessionForm.kt`, `domain/SessionEditing.kt`, `domain/SessionReplanner.kt`, `domain/SessionPrecalculator.kt`, `feature/session/NewSessionScreens.kt`, `feature/session/SessionFormLayout.kt`, `feature/session/NewSessionViewModel.kt`, ressources de chaînes ; tests `feature/session/`.

## Hors périmètre
Écran de résultat (084-f) ; import Intervals.icu (084-h) ; visibilité de la natation dans les listes (084-j).

## Notes reportées par la revue + QA du 084-c (08/12/2026)
- Le moteur refuse un ravitaillement déclaré hors eau libre (`FEED_SUPPORT_NOT_ALLOWED`, **y compris pour un sport à terre**) et des conditions d'eau pour un sport à terre (`WATER_CONDITIONS_NOT_ALLOWED`). Le formulaire doit donc **remettre à zéro** lieu, température de l'eau, combinaison et ravitaillement quand le sportif quitte la natation (ou passe d'eau libre à piscine pour le ravitaillement) ; test : natation eau libre avec ravitaillement → vélo ⇒ séance valide.

## Réalisation (développeur, 08/12/2026)
Branche `feature/084-e-natation-saisie` (depuis `feature/084-d-natation-donnees`, PR #155 non fusionnée ; à remettre sur `develop` après sa fusion).

- **CA1** : `SessionForm.waterVenue` / `feedSupport` ; `venue` = lieu choisi s'il est dans `Sport.waterVenues`, sinon le premier de `WaterVenue` présent (piscine) ; `feedSupportOffered` lu sur `WaterVenue.feedSupportPossible` ; `withWaterVenue` remet le ravitaillement à faux en piscine. Écran (`WaterSection.kt`) : « Lieu » (choix groupé Piscine / Eau libre), aide piscine, ligne entière « Ravitaillement prévu » avec interrupteur (eau libre seulement), aides activé / désactivé (« 1 h 30 » lu dans `SportRules.minDurationForIntakesMinutes`). Aucune comparaison de sport.
- **CA2** : un sport d'eau (`usesAirWeather` faux) n'affiche ni le bloc Météo ni « Récupérer la météo » ; `SessionWeatherController` (fetch, relance), `SessionPrecalculator` et `SessionReplanner` ne demandent ni position ni prévision. « Conditions de l'eau » (« Facultatif ») replié par défaut : « Eau de 18 à 24 °C, sans combinaison » / « Valeur par défaut · appuie pour régler », ou le résumé du réglage ; déplié : « Réglage de l'eau », champ « Température de l'eau » (°C, aide « De 0 à 40 °C. » lue dans `hydration.waterSweat`), « Combinaison », « Revenir à la valeur par défaut ». Hors bornes : `SessionField.WATER_TEMPERATURE`, texte de l'erreur du moteur sous le champ, bloc forcé déplié tant que l'erreur existe.
- **CA3** : modes `LEVEL` / `RPE` (`availableModes`, comme la course), même composant ; ni IF, ni puissance, ni FTP, ni travail prévu dans la saisie.
- **CA4** : `toRequest()` remplit `waterVenue`, `waterTemperatureCelsius`, `wetsuit`, `feedSupport` (faux en piscine) seulement pour un sport d'eau, et la météo de l'air seulement à terre ; `fieldIssues` contrôle la température de l'eau (et plus la météo de l'air pour un sport d'eau). `withSport` vers un autre sport remet lieu, eau, combinaison et ravitaillement à zéro ; un sport d'eau vide la météo de l'air (prévision, pic, fenêtre). Test des notes du 084-c : eau libre avec ravitaillement → vélo ⇒ séance valide.
- **CA5** : `SessionEditing.formOf` relit lieu, température, combinaison, ravitaillement ; `storedRequest()` les reprend des colonnes du 084-d quand `inputsJson` est illisible (`StoredCalculation.kt`, hors liste de la fiche, signalé). Replanification : eau conservée, `NOT_AUTO`, aucune prévision. Pré-calcul de l'accueil : séance de natation calculée sans position ni prévision.
- **CA6** : libellés texte du choix de lieu (boutons radio du kit), interrupteurs dans une ligne entière cliquable avec état `toggleableState`, ligne repliable avec `stateDescription` « replié » / « déplié » ; cibles : ligne ravitaillement 64 dp, ligne repliée 72 dp, bouton texte 48 dp (testé ≥ 48 dp). Textes tutoyés, espaces insécables avant °C.
- **CA7** : tests nouveaux (aucun test existant modifié) : `SwimmingSessionFormTest` (12), `SwimmingSessionFlowTest` (6, ViewModel + Room), `SwimmingFormScreenTest` (6, Robolectric), `SwimmingFormCaptureTest` (3 captures × 4 variantes × haut / bas).
- **CA8** : suite complète et release vertes en local ; CI à constater sur la PR.

### Fichiers
- `:app` main : `domain/SessionForm.kt`, `domain/SessionEditing.kt`, `domain/StoredCalculation.kt`, `domain/SessionReplanner.kt`, `domain/SessionPrecalculator.kt`, `feature/session/NewSessionScreens.kt`, `feature/session/SessionFormLayout.kt`, `feature/session/SessionWeatherController.kt`, `feature/session/WaterSection.kt` (nouveau), `res/values/strings_session_water.xml` (nouveau).
- `:app` tests (nouveaux) : `feature/session/SwimmingSessionFormTest.kt`, `SwimmingSessionFlowTest.kt`, `SwimmingFormScreenTest.kt`, `SwimmingFormCaptureTest.kt`.
- Documentation : `docs/architecture.md` (§ 4, historique 0.24), `docs/tests.md` (§ 128).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*Swimming*'` (dont 27 tests du ticket).
- Captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests '*SwimmingFormCaptureTest'` ⇒ `084-e-piscine-*`, `084-e-eau-libre-ravitaillement-*`, `084-e-eau-hors-bornes-*` (clair / sombre, 100 / 200 %, haut / bas).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` **verte** : app 2 357 (169 ignorés, dont les 3 captures), data 204 (1 ignoré), engine 611, network 143, 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` **vert**.
- Sur téléphone : rien de visible (natation masquée, D6) ; vélo, course, trail : formulaire, météo, modification inchangés.

### Points ouverts
1. Choix du sport : `SessionFormLayout.sportChoices` ajoute à la liste offerte le sport de la saisie **s'il en est absent** (tuile « Natation » sélectionnée dans un formulaire ouvert avec le sport fixé). Inatteignable par l'utilisateur avant le 084-j (aucun point d'entrée ne fixe la natation), mais à confirmer en revue au regard de D6 ; le 084-j supprimera ce cas avec `offered`.
2. Icône de la tuile « Natation » : provisoire (`ic_sport_other`), l'icône originale arrive au 084-j. Marques piscine / bouée (facultatives) non dessinées.
3. Résultat d'une séance de natation (bandeau météo de `ResultSource`, rien à prendre) : 084-f.
4. Texte « 18 à 24 °C » des résumés : repris de la maquette, non dérivé de la table du moteur (la ligne « sans température » n'a pas de bornes en paramètre).
