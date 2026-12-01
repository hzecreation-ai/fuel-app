# Ticket 076 — Choisir une séance Intervals.icu (J)

- **Statut** : à faire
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
