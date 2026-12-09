# Ticket 084-i — Natation : page « Comment c'est calculé »

- **Statut** : prêt pour PR
- **Taille** : S
- **Agent** : developpeur, puis revue + QA (relecture des textes par le PO)
- **Dépendances** : 084-c
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA10, CA18 ; ADR 013 (« la déclinaison par sport de la page méthode relève du 084 »)

## Objectif
Expliquer les règles de la natation sur la page « méthode » (INF-2), à partir des paramètres du moteur, avec leurs sources et leur statut.

## Critères d'acceptation
- [x] CA1 — Une section « Natation » décrit, en tutoyant : rien pendant en piscine ; en eau libre, prises seulement avec un ravitaillement et **au-delà de** 1 h 30 ; plafond 60 g/h (90 g/h avec « intestin entraîné », **au-delà de 2 h 30** seulement) ; rythme des prises (30 min, première à 60 min) ; boisson ≤ 400 mL/h et ≤ perte estimée (prévention de l'hyponatrémie) ; sudation d'après la température de l'eau et la combinaison (table), sans profil, intensité ni poids ; avertissement « eau chaude » ; conseils avant / après (décisions PO 08/12, Q3, Q4, Q6, Q8, Q9, Q11). Les chiffres sont **lus** dans `EngineParameters.DEFAULT.rulesFor(SWIMMING)` et la table du bloc `hydration`, pas recopiés dans les textes.
- [x] CA2 — Les valeurs [CHOIX PROJET] sont présentées comme telles, avec la recommandation de relecture par un diététicien du sport (CA20 du 084) ; aucune phrase sur le froid, l'hypothermie ou la désorientation comme effet de la nutrition (CA10).
- [x] CA3 — `ScheduleParametersGuardTest` : l'exception unique `MethodFacts.kt` reste unique ; la section natation passe par `scheduleFor(SWIMMING)` / `rulesFor(SWIMMING)`.
- [x] CA4 — Tests de la page (valeurs affichées = paramètres ; mutation d'un paramètre de test ⇒ texte changé) ; textes relus par le PO (noté ici). *Relecture PO du 09/12 (`docs/revues/2026-12-09-084i-textes-po.md`) : validés avec corrections, toutes appliquées (voir « Corrections après relecture du PO »).*
- [ ] CA5 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte. *Local : voir `docs/tests.md` § 132 ; CI à faire.*

## Fichiers concernés
`app/.../feature/settings/MethodFacts.kt`, `MethodScreen.kt`, ressources de chaînes ; tests `feature/settings/`.

## Hors périmètre
Pages « méthode » propres aux autres sports.

## Réalisation (09/12/2026, développeur)
Branche `feature/084-i-natation-methode` (depuis la branche du 084-g). Aucune règle ni valeur du moteur changée ; vélo, course, trail : aucun test existant modifié ; corpus `golden/engine-v7` et `engine-v8` intacts.

**Faits lus dans le moteur** — `MethodFacts.Swimming` (`MethodFacts.kt`), construit **uniquement** par `rulesFor(SWIMMING)`, `scheduleFor(SWIMMING)` et `hydration.waterSweat` :
- durée minimale des prises (90 min), message « accompagnateur » (120 min) ;
- plafond des glucides **effectif**, comme le moteur : le plus bas du plafond du sport et de celui de la méthode du ressenti (60 g/h) ; plafond « intestin entraîné » (90 g/h ; `null` s'il ne relève rien) et sa durée (150 min) ;
- intervalle, bornes et fenêtres de l'échéancier effectif (30 min, 20–45, 45 / 15) ; **première prise** = premier créneau de `IntakeScheduler(scheduleFor(SWIMMING)).carbSlots` (60 min), pas un calcul de l'écran ; eau et sel aux arrêts (`windowsApplyToAllIntakes`) ;
- plafond d'eau du sport (400 mL/h) et part maximale de la perte (80 %) ;
- table de sudation dans l'eau : paliers et leurs bornes (incluses ou non, `SweatBand.bounds`), perte sans température, seuil et plancher de la combinaison, seuils « eau chaude » ;
- conseils avant / après (seuils de durée, collation) ; récupération CAL-3.

Une règle absente des paramètres (`null`) retire sa phrase ; un seuil de conseil > 0 ajoute « (séance de … ou plus) ».

**Écran** — `MethodSwimmingSection.kt` : `swimmingMethodBlocks` (textes, testables sans Compose) et la section : paragraphes, table en liste à puces, conseils avant / après (mêmes textes `engine_advice_*` que le résultat du 084-f), statut des valeurs en `InfoBlock`. Placée après « Après l'effort » ; sources propres à la natation ajoutées à la liste « Sources ». `MethodScreen` gagne `showSwimming` (par défaut `Sport.SWIMMING.ui.offered`, donc **cachée** tant que la natation est masquée, D6) et `scrollState` (captures).

**Docs** : `docs/architecture.md` (§ 6.0, ligne du garde-fou ; version 0.27), `engine/SOURCES.md` (section natation : affichage sur la page et références complètes de Macaluso 2011 et Shaw 2014).

**À faire au 084-j** : la suppression de `SportUi.offered` touchera ce nouveau lecteur (`MethodScreen`, paramètre `showSwimming`) : le retirer et montrer la section toujours.

### Textes rédigés (version initiale, relue par le PO ; corrections plus bas) — `res/values/strings_method_swimming.xml`
- `method_swimming_title` : « Natation »
- `method_swimming_intro` : « On ne mange ni ne boit en nageant : la natation a ses propres règles, qui remplacent celles des sections précédentes quand elles diffèrent. L'intensité se donne au ressenti. »
- `method_swimming_pool` : « En piscine, rien n'est prévu pendant la séance, quelle que soit sa durée : ni glucides, ni eau, ni sodium. Au bord, quelques gorgées selon ta soif restent possibles. Tout se joue avant et après. »
- `method_swimming_open_water` : « En eau libre, des prises ne sont prévues que si tu déclares un ravitaillement (accompagnateur en bateau ou en kayak, ponton, gel glissé dans la combinaison), et seulement au-delà de %1$s de nage : à %1$s pile, rien n'est prévu pendant. Chaque prise se fait à l'arrêt. »
- `method_swimming_no_feed` : « Sans ravitaillement déclaré, rien n'est prévu pendant, quelle que soit la durée. »
- `method_swimming_escort` : « Au-delà de %1$s sans ravitaillement, l'appli te conseille de prévoir un accompagnateur. »
- `method_swimming_carbs` : « Avec un ravitaillement, les glucides sont lus dans le même tableau durée × intensité ressentie qu'en course à pied, sans minimum, et plafonnés à %1$s g/h : tu avales chaque prise d'un coup, à l'arrêt dans l'eau, et au-delà ton intestin risque de ne pas suivre. »
- `method_swimming_trained_gut` : « Si tu as coché « intestin entraîné » au profil, le plafond monte à %1$s g/h, seulement au-delà de %2$s. » (variante sans durée : `method_swimming_trained_gut_any_duration`)
- `method_swimming_carbs_sources` : « Ces plafonds sont des choix prudents de l'appli, appuyés sur les repères publiés pour les efforts longs (Jeukendrup, 2014 ; Thomas, Erdman et Burke, 2016). »
- `method_swimming_rhythm` : « Les prises sont prévues toutes les %1$s min, réglable de %2$s à %3$s min dans le plan ; cet intervalle passe avant celui de ton profil. Aucune prise avant %4$s min de nage ni dans les %5$s dernières minutes. »
- `method_swimming_first_intake` : « Avec l'intervalle par défaut, la première prise tombe à %1$s de nage. »
- `method_swimming_water_at_stops` : « L'eau et le sel suivent ces mêmes arrêts : en nageant, il n'y a pas de boisson en continu. »
- `method_swimming_water` : « Aux arrêts, la boisson est d'au plus %1$s mL/h et ne dépasse jamais %2$s % de ta perte de sueur estimée : en eau libre, tu avales aussi de l'eau, et boire plus que ce que tu perds expose à l'hyponatrémie (sodium du sang trop bas ; Hew-Butler et al., 2015). Un léger manque d'eau vaut mieux qu'un excès. Le sodium suit la règle de la section « Eau et sodium », appliquée à ce volume. » (variante sans plafond du sport : `method_swimming_water_no_cap`)
- `method_swimming_sweat` : « Ta perte de sueur dans l'eau est lue dans une table, d'après la température de l'eau et la combinaison seulement : ni ton profil de transpiration, ni ton intensité, ni ton poids, ni la météo de l'air. Les mesures publiées dans l'eau sont trop rares pour en tenir compte ; elles montrent une sueur plus faible qu'à terre, qui augmente avec la chaleur de l'eau (Cox et al., 2002 ; Macaluso et al., 2011). »
- Lignes de la table : `method_swimming_band_line` « %1$s : %2$s mL/h » ; bornes `method_swimming_band_*` : « Moins de %1$s °C », « Jusqu'à %1$s °C », « Plus de %1$s °C », « %1$s °C et plus », « De %1$s à %2$s °C », « De %1$s à moins de %2$s °C », « Plus de %1$s jusqu'à %2$s °C », « Plus de %1$s à moins de %2$s °C », « Toute température ». Rendu par défaut : « Moins de 18 °C : 200 mL/h », « De 18 à 24 °C : 300 mL/h », « Plus de 24 jusqu'à 28 °C : 500 mL/h », « Plus de 28 °C : 800 mL/h ».
- `method_swimming_sweat_wetsuit` : « Avec la combinaison, à partir de %1$s °C, la perte retenue est d'au moins %2$s mL/h. Sans température saisie : %3$s mL/h, avec ou sans combinaison (l'appli ne suppose pas une eau chaude). »
- `method_swimming_warm` : « Au-delà de %1$s °C, ou de %2$s °C avec la combinaison, un avertissement « eau chaude » s'affiche : ton corps évacue mal la chaleur, même en nageant. Ralentis et écoute les signes de surchauffe ; boire davantage ne t'en protège pas. » (fin = texte du PO, Q11)
- `method_swimming_advice_intro` : « Avant et après, le résultat de la séance affiche ces conseils : » ; puis, en liste, les textes existants `engine_advice_before_carb_meal`, `engine_advice_before_water_glass`, `engine_advice_after_drink_to_thirst`, `engine_advice_after_usual_meal` et deux nouveaux :
  - `method_swimming_advice_snack` : « Avant une séance de %1$s ou plus : une collation de %2$s à %3$s g de glucides dans les %4$s min avant. »
  - `method_swimming_advice_recovery` : « Après : %1$s à %2$s g de glucides dans les %3$s min qui suivent. »
  - `method_swimming_advice_from` (seuil > 0, inutilisé avec les valeurs actuelles) : « %1$s (séance de %2$s ou plus) »
- `method_swimming_status` (bloc d'information) : « Choix de l'appli, à faire relire : le seuil de %1$s, le plafond de %2$s g/h, le rythme de %3$s min, le plafond d'eau, la table de sueur dans l'eau, la collation avant et les seuils de l'eau chaude. Les mesures publiées dans l'eau sont rares et portent sur peu de nageurs : ces valeurs prudentes restent à faire relire par un diététicien du sport. »
- `method_swimming_sources` (ajoutées à la liste « Sources ») : « Cox et al., J Sci Med Sport, 2002 : pertes d'eau et boissons des nageurs et des joueurs de water-polo de haut niveau. » ; « Macaluso et al., Science & Sports, 2011 : déshydratation des nageurs selon la température de l'eau. » ; « Shaw et al., Int J Sport Nutr Exerc Metab, 2014 : nutrition en eau libre. » ; « World Triathlon (règles de la combinaison) et World Aquatics (température de l'eau en eau libre) : repères des seuils de l'eau chaude. »

Questions au PO :
1. Statut : un bloc « Choix de l'appli, à faire relire » en fin de section, plus une phrase dans le paragraphe des glucides ; préfères-tu une mention à chaque valeur ?
2. Les 30–60 g/h publiés (Thomas 2016 ; Kerksick 2017) ne sont pas cités en chiffres : ce ne sont pas des paramètres du moteur (règle « aucun chiffre en dur »). Suffisant ?
3. Les conseils « avant » repris tels quels (« 2 à 3 h avant », « au moins 2 h avant ») restent des constantes de texte, comme au résultat (suivi « champ du moteur » déjà noté au 084-j).

### Captures de contrôle (relues)
`docs/captures/084-i-methode-natation-{clair,sombre}-01…07.png` et `084-i-methode-natation-{clair,sombre}-200-01…20.png` (non versionnées, `FUEL_CAPTURES_DIR`) : de « Natation » jusqu'au bas de la page (sources, version), 360 × 780 dp. Rien de coupé ni de superposé à 200 % ; bloc de statut lisible en sombre ; écart rétabli entre la table et le paragraphe suivant.

## Comment tester
- Tests : `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.settings.MethodSwimmingTest' --tests 'app.fuel.ScheduleParametersGuardTest' --tests 'app.fuel.NumberUnitSpaceGuardTest'`.
- Captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.settings.MethodSwimmingCaptureTest'`.
- Sur téléphone : section invisible avant le 084-j (D6) ; la page « Comment c'est calculé » doit rester identique à aujourd'hui.
- Suite complète : voir `docs/tests.md` § 132.

## Revue + QA (09/12/2026)
Passe unique revue de code + QA sur `feature/084-i-natation-methode` (commit 33fbd31, diff contre `origin/feature/084-g-natation-plan`). Textes : fond métier laissé à la relecture du PO (`docs/revues/2026-12-09-084i-textes-po.md`).

**Verdict : validé côté revue + QA**, sans bug bloquant ni majeur. Restent hors QA : relecture des textes par le PO (CA4) et CI (CA5).

### Critères d'acceptation
| CA | Verdict | Preuves |
|---|---|---|
| CA1 | OK | Lecture : `MethodFacts.swimming()` ne lit que `rulesFor(SWIMMING)`, `scheduleFor(SWIMMING)`, `hydration.waterSweat`, `hydration.maxReplacementFractionOfSweat`, `perceivedEffort.softCapGramsPerHour` (plafond de la méthode, même `minOf` que `PerceivedEffortCarbCalculator`, ticket 111) et `IntakeScheduler(scheduleFor(SWIMMING)).carbSlots` pour la première prise. Aucun nombre dans `strings_method_swimming.xml` hors arguments et années (test `…quote no hard-coded number…`). **Contre-épreuve** sur le moteur lui-même (`SportRules` natation : 90 → 100 min, 60 → 55 g/h, fenêtre de début 45 → 65 min ; palier 18–24 °C inclus → 18–25 °C exclu ; plafond de la méthode 90 → 80 g/h) : texte rendu « au-delà de 1 h 40 », « plafonnés à 55 g/h », « le plafond monte à 80 g/h » (plafond effectif = méthode), « Aucune prise avant 65 min », « la première prise tombe à 1 h 30 », « De 18 à moins de 25 °C », « De 25 à 28 °C » ; puis `git checkout`, diff vide. |
| CA2 | OK | Bloc `InfoBlock` « Choix de l'appli, à faire relire … diététicien du sport » (dernier bloc, test) ; aucune occurrence de froid / hypotherm / désorient / frisson / grelott dans les chaînes, les sources ni le texte rendu (`MethodSwimmingTest`). |
| CA3 | OK | `ScheduleParametersGuardTest` non modifié par le diff et vert ; `EXCEPTIONS` = `MethodFacts.kt` seul ; `swimming()` ne touche pas `parameters.schedule`. |
| CA4 | Tests OK ; relecture PO à faire | `MethodSwimmingTest` (12) : valeurs = paramètres, mutation de paramètres ⇒ texte changé, règle `null` ⇒ phrase retirée. Ajout QA `MethodSwimmingBoundsQaTest` (4), voir ci-dessous. Relecture PO en cours (fichier séparé). |
| CA5 | Local OK ; CI non vérifiée | Voir `docs/tests.md` § 132.3. |

### Points vérifiés
- **Masquage D6** : `MethodScreen(showSwimming = Sport.SWIMMING.ui.offered)` ; section et sources absentes par défaut (test Compose). Note ajoutée dans la fiche [084-j](084-j-natation-catalogue-visible.md) (retirer `showSwimming` avec `SportUi.offered`, adapter les deux tests) : elle n'y figurait pas, seulement ici.
- **Bornes de la table de sueur** : la déduction des bornes (`MethodFacts.sweatBands`, borne basse = borne haute du palier précédent, incluse si celle-ci était exclue) était testée seulement sur la forme des libellés, **pas contre le moteur**. Ajout de `MethodSwimmingBoundsQaTest` : pour chaque palier affiché, `WaterSweatParameters.bandRateAt` aux bornes donne le débit du palier si la borne est dite incluse, un autre sinon (table par défaut, et table de test à 5 paliers aux bornes mêlées : « Jusqu'à 16 °C », « Plus de 16 à moins de 20,5 °C », « De 20,5 à moins de 25 °C », « De 25 à 29 °C », « Plus de 29 °C ») ; « Au-delà de 28 / 24 °C » = `isWarm` strict ; « à partir de 22 °C » = plancher de la combinaison inclus (par `SessionEngine`). Test de mutation : `lowerInclusive = previous != null` ⇒ 2 échecs ; annulé.
- **Sources** : Jeukendrup 2014, Thomas/Erdman/Burke 2016, Hew-Butler 2015, Cox 2002, Macaluso 2011, Shaw 2014, World Triathlon, World Aquatics : toutes présentes dans `engine/SOURCES.md` (sections sudation dans l'eau et règles de la natation) ; références complètes de Macaluso et Shaw ajoutées par le développeur. Cohérent.
- **Captures relues** (`docs/captures/084-i-methode-natation-*`) : clair 01, 02, 03 ; sombre 04, 05 ; clair-200 08, 20 ; sombre-200 12. Rien de coupé ni de superposé ; table en puces lisible ; bloc de statut contrasté en sombre ; sources et version en bas.

### Observations (mineures, non bloquantes)
- À 200 %, « 200 mL/h » se coupe en « 200 mL/ » + « h » (capture `clair-200-08`) : même coupure à la barre oblique que celle déjà notée au [BUG-101](BUG-101-espace-fine-milliers-peu-visible.md) (« mg/h » du résultat), comportement commun de l'appli, pas propre au 084-i.
- `method_swimming_status` cite toujours « le plafond d'eau » et « la collation avant », même si ces règles devenaient `null` ; sans effet en v8, reporté en note au 084-j.

## Corrections après relecture du PO (09/12/2026, développeur)
Relecture : [`docs/revues/2026-12-09-084i-textes-po.md`](../revues/2026-12-09-084i-textes-po.md) (« validés avec corrections »). Textes repris mot pour mot dans `strings_method_swimming.xml` :
- **Bloquantes** :
  - `method_swimming_escort` : « En eau libre, au-delà de %1$s sans ravitaillement, l'appli te conseille de prévoir un accompagnateur. »
  - `method_swimming_carbs` : « … qu'en course à pied et en trail (une séance facile reçoit donc peu), et plafonnés à %1$s g/h : … » (« sans minimum » retiré).
  - `method_swimming_sweat_wetsuit` : « Ces valeurs valent sans combinaison. » en tête.
  - `method_swimming_advice_from` : « %1$s Seulement pour une séance de %2$s ou plus. »
  - `method_swimming_status` : « Choix de l'appli : le seuil de %1$s, le plafond de %2$s g/h, la durée à partir de laquelle « intestin entraîné » joue, le rythme de %3$s min, … » (plus de redite « à faire relire » ; aucun chiffre en dur, aucun nouvel argument).
- **Recommandées** :
  - `method_swimming_intro` : les quatre points qui changent sont nommés (horaires des prises, boissons en continu, estimation de la sueur, plafond des glucides).
  - `method_swimming_open_water` : « … et si la séance dure plus de %1$s (à %1$s pile, rien n'est prévu pendant). … ».
  - `method_swimming_rhythm` : « cet intervalle remplace celui de ton profil ».
  - Bornes : « Plus de %1$s et jusqu'à %2$s °C », « Plus de %1$s et moins de %2$s °C ».
- **Tests** : attentes de `MethodSwimmingTest` mises à jour (nouvelles phrases, nouvelles assertions sur la relecture) ; `MethodSwimmingBoundsQaTest` : libellés « et jusqu'à » / « et moins de » (même vérification contre le moteur), vert.
- **084-j** : retouches des sections communes (question 5 du PO : « À terre, » en tête de `method_hydration_sweat` et `method_schedule_drinks`, renvoi à la section « Natation » à la fin de `method_perceived_examples`) ajoutées à sa fiche, pas faites ici.
- **Captures** refaites et relues (`docs/captures/084-i-methode-natation-*`, clair, sombre, 200 %) : nouvelles phrases visibles, rien de coupé.
