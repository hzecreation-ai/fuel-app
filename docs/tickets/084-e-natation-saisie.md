# Ticket 084-e — Natation : saisie d'une séance

- **Statut** : à faire
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-a (maquette « saisie » validée), 084-d ; réponse du PO à la question 10 (niveaux d'intensité) et 12 (bornes de température) — **répondues le 08/12/2026** (CA2, CA3)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décisions D1, D2, D6

## Objectif
Permettre de saisir, modifier et replanifier une séance de natation selon la maquette validée. La natation reste masquée dans les listes de choix (D6) : les tests ouvrent le formulaire avec le sport fixé ; elle devient choisissable au 084-j.

## Critères d'acceptation
- [ ] CA1 — Sport « Natation » : choix **piscine / eau libre** (lu dans `Sport.waterVenues`, sans comparaison de sport) ; en eau libre seulement, l'interrupteur « Ravitaillement prévu » (faux par défaut) ; en piscine, aucun champ de ravitaillement.
- [ ] CA2 — Conditions : **pas** de bloc météo de l'air ni de recherche de position pour un sport d'eau ; réglage **facultatif** de la température de l'eau et de la combinaison, replié par défaut, avec la valeur par défaut affichée (18–24 °C, sans combinaison) (CA12 du 084) ; températures acceptées **0 à 40 °C** (décision PO 08/12, Q12), saisie hors bornes refusée avec le texte de l'erreur du moteur.
- [ ] CA3 — Intensité au **ressenti seul** (CA15 du 084) : **les 5 niveaux nommés (Très facile à Course) et le RPE 1–10, exactement comme en course à pied** (décision PO 08/12, Q10) ; aucun champ de puissance (`supportsPower = false`), ni FC, ni allure aux 100 m.
- [ ] CA4 — `SessionForm.toRequest()` remplit `waterVenue`, `waterTemperatureCelsius`, `wetsuit`, `feedSupport` (faux en piscine) ; `fieldIssues` couvre les champs nouveaux. Changer de sport vide les champs d'eau (et un sport d'eau vide la météo de l'air).
- [ ] CA5 — **Modification** d'une séance enregistrée (ticket 023, `SessionEditing`) et **replanification** (053, `SessionReplanner`) : champs d'eau relus depuis les colonnes (084-d) et conservés ; pré-calcul de l'accueil (`SessionPrecalculator`) sans erreur pour une séance de natation.
- [ ] CA6 — Accessibilité minimale : libellés (sémantique) du choix piscine / eau libre, de l'interrupteur et du réglage d'eau ; cibles ≥ 48 dp. Textes tutoyés.
- [ ] CA7 — Tests : `SessionForm` (piscine, eau libre avec et sans ravitaillement, température absente / saisie / hors bornes, combinaison) ; ViewModel de saisie avec une séance de natation ; capture d'écran de contrôle des deux variantes ; aucun test existant des trois autres sports modifié.
- [ ] CA8 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
`app/.../domain/SessionForm.kt`, `domain/SessionEditing.kt`, `domain/SessionReplanner.kt`, `domain/SessionPrecalculator.kt`, `feature/session/NewSessionScreens.kt`, `feature/session/SessionFormLayout.kt`, `feature/session/NewSessionViewModel.kt`, ressources de chaînes ; tests `feature/session/`.

## Hors périmètre
Écran de résultat (084-f) ; import Intervals.icu (084-h) ; visibilité de la natation dans les listes (084-j).

## Notes reportées par la revue + QA du 084-c (08/12/2026)
- Le moteur refuse un ravitaillement déclaré hors eau libre (`FEED_SUPPORT_NOT_ALLOWED`, **y compris pour un sport à terre**) et des conditions d'eau pour un sport à terre (`WATER_CONDITIONS_NOT_ALLOWED`). Le formulaire doit donc **remettre à zéro** lieu, température de l'eau, combinaison et ravitaillement quand le sportif quitte la natation (ou passe d'eau libre à piscine pour le ravitaillement) ; test : natation eau libre avec ravitaillement → vélo ⇒ séance valide.
