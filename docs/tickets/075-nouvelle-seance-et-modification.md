# Ticket 075 — Nouvelle séance et modification d'une séance (J)

- **Statut** : à faire
- **Taille** : M/L
- **Dépendances** : 065 (le résultat sort de `NewSessionScreens.kt` dans son premier commit), 058, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.3 ; planche 2 écran 1 ; tickets 010, 011, 023, BUG-018, BUG-019, BUG-033 ; CAL-1, CAL-2, HYD-2
- **Parallélisme** : en même temps que 076 (ce ticket possède `NewSessionScreens.kt` hors résultat, `WeatherSection.kt`, `SessionEditScreens.kt` ; 076 possède `IntervalsSection.kt` et `IntervalsPick.kt`) et que les autres écrans.

## Objectif
Le formulaire de J : raccourci Intervals.icu en première ligne, sport, jour et mode d'intensité en choix groupés, champs habillés, « Calculer » en bouton géant flottant. Même formulaire, pré-rempli, pour « Modifier la séance ».

## Périmètre
- `NewSessionScreens.kt` (formulaire) : `ChoiceGroup` pour le sport (citron plein), le jour (Aujourd'hui, Demain, date) et le mode d'intensité (IF, puissance, ressenti, type de séance) ; `FuelNumberField` (heure, durée en heures + minutes, distance et D+ en trail, IF…) ; aide sous le champ (« FTP du profil : 210 W ») ; « Calculer » en `FloatingBottomAction`.
- `WeatherSection.kt` : météo en bloc connecté ; chargement en ligne fantôme ; hors ligne → « Météo indisponible : saisis-la » (jaune) ; attribution Open-Meteo conservée.
- `SessionEditScreens.kt` : titre « Modifier la séance », paire « Supprimer » (`Danger`) + « Recalculer », dialogues de confirmation inchangés.

## Critères d'acceptation
- [ ] CA1 : aucun bouton radio brut ; les choix exposent l'état sélectionné (tests existants qui vérifient la sélection verts).
- [ ] CA2 : le champ actif reste visible au-dessus du clavier et du bouton flottant (BUG-018).
- [ ] CA3 : une erreur indique le champ par contour + icône + phrase.
- [ ] CA4 : à 200 %, les champs côte à côte s'empilent.
- [ ] CA5 : libellés existants conservés ; saisie et étape conservées à la mort du processus ; modifications non enregistrées protégées au retour.
- [ ] CA6 : modification : suppression et recalcul (règles du 023 : horaires gardés si seul le départ change, sinon confirmation) inchangés.

## Tests existants impactés
`NewSessionFlowTest`, `NewSessionViewModelTest` (inchangé), `SessionQaTest`, `SessionFormTest`, `SessionEditScreenTest`, `Weather*Test`, `TutoiementCaptureTest` : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : vélo avec IF, course au ressenti, trail (distance + D+), erreur de saisie, météo hors ligne, modification → `docs/captures/075-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
