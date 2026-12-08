# Ticket 084-f — Natation : résultat, détail du calcul, conseils avant / après

- **Statut** : à faire
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-e ; maquettes 084-a (« résultat ») validées
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — note technique (b), décision D4

## Objectif
Afficher le résultat d'une séance de natation à partir du seul résultat du moteur (`intakesDuring`, conseils, avertissements, étapes), sans aucune règle de sport dans l'écran.

## Critères d'acceptation
- [ ] CA1 — **Rien pendant** : quand `intakesDuring` est `None`, l'écran de résultat montre « Pendant : rien à prendre » et la raison (piscine, durée, pas de ravitaillement), **sans** jauges de glucides / eau / sodium ni bouton « Ravito » ; CA3, CA5 et CA6 du 084 (piscine 60 min, toute durée en piscine, eau libre sans ravitaillement).
- [ ] CA2 — **Conseils avant / après** rendus depuis les codes du moteur, textes tutoyés : avant (repas ou collation riche en glucides 2–3 h avant ; grand verre d'eau au moins 2 h avant ; collation 30–60 g dans l'heure avant quand le moteur la prescrit, CA4 et CA7 du 084) ; après (bois selon ta soif ; conseil de récupération CAL-3 — 24–30 g de glucides dans les 15 min — puis ton repas habituel : décision PO 08/12, Q9). **Jamais** « bois beaucoup » ni volume d'eau chiffré après la séance (CA14 du 084, branche pesée retirée, Q7). Repas 2–3 h avant et verre d'eau affichés pour toutes les séances de natation ; collation 30–60 g à partir de 75 min (Q8).
- [ ] CA2 bis — **Avertissement « eau chaude »** quand le moteur l'émet (CA21 du 084, Q11) ; texte proposé par le PO : « Eau chaude : ton corps évacue mal la chaleur, même en nageant. Ralentis et écoute les signes de surchauffe ; boire davantage ne t'en protège pas. » Affiché aussi pour une séance sans prise.
- [ ] CA3 — Message « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur » quand le moteur l'émet (eau libre sans ravitaillement, CA6 du 084).
- [ ] CA4 — **Eau libre avec ravitaillement** : cibles par heure (CA8, CA9 du 084) ; l'étape « Plafond » du détail affiche le plafond retenu **et son origine** (plafond de la natation, « intestin entraîné », ou plafond de la méthode — risque « double plafond » de l'ADR 013) ; plafond d'eau de 400 mL/h nommé quand il s'applique.
- [ ] CA5 — **Détail du calcul** d'une séance de natation : sudation estimée d'après l'eau (température retenue ou « valeur par défaut », combinaison), présentée comme une « estimation moyenne d'après l'eau » (ni profil de sudation, ni intensité, ni poids : décision PO 08/12, Q6), jamais l'air ; pour une séance sans prise, seulement la durée, l'estimation de la perte et la perte de poids attendue (aucune étape de cible, voir note technique (b)).
- [ ] CA6 — **Séance enregistrée** (historique, carte de l'accueil) : même affichage à partir du recalcul (`SessionTargets`) ; si seules les cibles enregistrées sont lisibles, des cibles toutes nulles valent « rien pendant ».
- [ ] CA7 — Aucun texte ne parle de froid, d'hypothermie ni de désorientation comme d'un effet de la nutrition (CA10 du 084) : test sur les chaînes de la natation.
- [ ] CA8 — Tests : modèle d'écran du résultat (`ResultScreenModel`) pour piscine 60 min / 2 h, eau libre sans ravitaillement 3 h, avec ravitaillement 1 h 15 et 3 h (avec et sans intestin entraîné) ; captures de contrôle ; vélo, course et trail inchangés (tests existants verts sans changement de valeur attendue).
- [ ] CA9 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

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
