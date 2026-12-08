# Ticket 084-i — Natation : page « Comment c'est calculé »

- **Statut** : à faire
- **Taille** : S
- **Agent** : developpeur, puis revue + QA (relecture des textes par le PO)
- **Dépendances** : 084-c
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA10, CA18 ; ADR 013 (« la déclinaison par sport de la page méthode relève du 084 »)

## Objectif
Expliquer les règles de la natation sur la page « méthode » (INF-2), à partir des paramètres du moteur, avec leurs sources et leur statut.

## Critères d'acceptation
- [ ] CA1 — Une section « Natation » décrit, en tutoyant : rien pendant en piscine ; en eau libre, prises seulement avec un ravitaillement et **au-delà de** 1 h 30 ; plafond 60 g/h (90 g/h avec « intestin entraîné », **au-delà de 2 h 30** seulement) ; rythme des prises (30 min, première à 60 min) ; boisson ≤ 400 mL/h et ≤ perte estimée (prévention de l'hyponatrémie) ; sudation d'après la température de l'eau et la combinaison (table), sans profil, intensité ni poids ; avertissement « eau chaude » ; conseils avant / après (décisions PO 08/12, Q3, Q4, Q6, Q8, Q9, Q11). Les chiffres sont **lus** dans `EngineParameters.DEFAULT.rulesFor(SWIMMING)` et la table du bloc `hydration`, pas recopiés dans les textes.
- [ ] CA2 — Les valeurs [CHOIX PROJET] sont présentées comme telles, avec la recommandation de relecture par un diététicien du sport (CA20 du 084) ; aucune phrase sur le froid, l'hypothermie ou la désorientation comme effet de la nutrition (CA10).
- [ ] CA3 — `ScheduleParametersGuardTest` : l'exception unique `MethodFacts.kt` reste unique ; la section natation passe par `scheduleFor(SWIMMING)` / `rulesFor(SWIMMING)`.
- [ ] CA4 — Tests de la page (valeurs affichées = paramètres ; mutation d'un paramètre de test ⇒ texte changé) ; textes relus par le PO (noté ici).
- [ ] CA5 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
`app/.../feature/settings/MethodFacts.kt`, `MethodScreen.kt`, ressources de chaînes ; tests `feature/settings/`.

## Hors périmètre
Pages « méthode » propres aux autres sports.
