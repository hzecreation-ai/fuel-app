# Ticket 076 — Choisir une séance Intervals.icu (J)

- **Statut** : en revue
- **Taille** : S
- **Dépendances** : 058
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.4 ; tickets 018, 022, 036 ; INT-1
- **Parallélisme** : en même temps que 075 (ce ticket possède `IntervalsSection.kt` et `IntervalsPick.kt`) et que les autres écrans.

## Objectif
La liste des séances Intervals.icu à choisir reprend la ligne des séances à venir de l'accueil : liste segmentée groupée par jour, pastille « Déjà planifiée » pour une séance déjà importée.

## Périmètre
- `IntervalsSection.kt` : ligne « Choisir une séance Intervals.icu » du formulaire en `SegmentedItem` avec chevron ; liste groupée par jour (jour, nom, sport, heure, durée) ; `StatusPill` « Déjà planifiée » ; états vide (« Aucune séance dans les 7 jours »), erreur de clé ou réseau (`ErrorBanner` + « Ouvrir les réglages »), chargement (3 lignes fantômes).
- `IntervalsPick.kt` : adoption du kit.

## Critères d'acceptation
- [ ] CA1 : une ligne = une cible ≥ 56 dp.
- [ ] CA2 : le jour est lisible sans couleur (texte).
- [ ] CA3 : l'erreur ne vide pas l'écran précédent ; le retour ne perd pas la saisie en cours.
- [ ] CA4 : séance déjà enregistrée : ouverture inchangée (036) ; séance terminée : fiche (045).

## Tests existants impactés
`IntervalsPickQaTest`, `IntervalsPickCaptureTest`, `IntervalsCaptureTest`, `IntervalsQaTest` : textes conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre : liste, vide, erreur de clé, chargement → `docs/captures/076-*.png`. Installation sur le S25 (avec le compte Intervals.icu du porteur) ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)
### Fait
- `IntervalsSection.kt` :
  - ligne « Choisir une séance Intervals.icu » du formulaire : `SegmentedItem` du kit (logo Intervals.icu décoratif `IntervalsLogo`, chevron, cible ≥ 56 dp, désactivée pendant le calcul comme avant, BUG-054) à la place du bouton à contour ;
  - séance appliquée : `SegmentedBlock` connecté sous la ligne de choix (même groupe), jetons du thème (marges, styles), « Utiliser N W comme FTP » en `FuelButton` tonal 48 dp ; texte d'erreur « À compléter » toujours en `colorScheme.error` sur la carte (BUG-097, `ThemeJQaTest`) ;
  - liste : `UpcomingDays(knownTimeFirst = true)` (**BUG-127, partie Nouvelle séance**) : même ordre que l'accueil et « Tout voir », heures connues d'abord puis heures inconnues (minuit pile, sans heure) ; marges en jetons.
- Lignes de la liste, états et pastilles : déjà ceux de l'accueil depuis le 064 (`IntervalsRow`, `UpcomingStates`) : jour écrit en titre de jour (CA2), logo Intervals.icu seul (`IntervalsMark`, comme l'accueil), pastilles « Enregistrée » / « Terminée » / « À compléter » / « Pas encore planifiée » / « Course A », lignes fantômes (3, `LoadingBlock`), bandeau d'erreur `ErrorBanner`, texte vide. Rien à refaire.
- `IntervalsPick.kt` : aucune interface (source, erreurs, pré-remplissage) ; rien à adopter du kit, inchangé.
- `strings_intervals.xml` : espace insécable entre le nombre et son unité (« 250 W », « 70 g/h ») des textes FTP et cible glucides (le « W » passait seul à la ligne à 200 %). Aucun libellé renommé.
- Hors périmètre, signalé : `home/UpcomingTiles.kt`, commentaire de `UpcomingDays` mis à jour (plus de « à revoir au 076 »), aucun code changé.

### Tests
- `IntervalsSectionJTest` (nouveau) : ordre BUG-127 et pas de « 0 h 00 » lu dans la liste de Nouvelle séance ; logo, « Pas encore planifiée », jour écrit, ligne ≥ 56 dp cliquable ; ligne de choix du formulaire ≥ 56 dp, désactivée pendant le calcul ; séance appliquée (champs manquants, bouton FTP ≥ 48 dp).
- `IntervalsPickJCaptureTest` (nouveau, captures seulement) → `docs/captures/076-*.png` (après) et `076-avant-*.png` : liste clair / sombre / 200 %, vide, clé refusée, chargement (clair et sombre), formulaire seul, avec séance appliquée (clair, sombre, 200 %).
- Tests existants (`IntervalsPickQaTest`, `IntervalsPickCaptureTest`, `IntervalsCaptureTest`, `IntervalsQaTest`, `IntervalsPickTest`…) : inchangés, verts ; aucun test retiré.

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.Intervals*"`.
2. Sur le S25 : Nouvelle séance › ligne « Choisir une séance Intervals.icu » (logo, chevron) ; la liste suit l'ordre de l'accueil (une séance posée à minuit passe après celles à heure connue du même jour) ; toucher une séance non enregistrée pré-remplit le formulaire, la séance apparaît sous la ligne de choix ; séance enregistrée : ouverture inchangée (036) ; terminée : sa fiche (045). Couper le réseau : bandeau d'erreur, le formulaire et sa saisie restent au retour (CA3).

### Hypothèses (à valider PO / porteur)
- **« Déjà planifiée »** (§3.4) : non créée. La liste garde les pastilles de l'accueil (« Enregistrée », « Terminée », et « Pas encore planifiée » depuis le retour du porteur au 064) pour rester identique à l'accueil ; « Enregistrée » joue le rôle de « Déjà planifiée ». À trancher si le porteur veut ce mot.
- **Texte vide** : celui de l'accueil (« Aucune séance planifiée ces 7 prochains jours. ») plutôt que « Aucune séance dans les 7 jours » (même sens, texte partagé).
- **Erreur de clé** : bandeau de l'accueil avec « Vérifier la clé » (ouvre Réglages › Intervals.icu) plutôt que « Ouvrir les réglages » (même action, libellé partagé et cherché par les tests).
- La pastille « Pas encore planifiée » a du sens ici : elle dit que la séance n'est pas encore dans l'appli ; la toucher la pré-remplit.
