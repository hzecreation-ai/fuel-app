# Ticket 066 — Composer le ravito (J)

- **Statut** : à faire
- **Taille** : M/L
- **Dépendances** : 058, 059, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.7 ; planche 1 écran 3 ; tickets 013, 027, 029, 046, 049, 050, 055 ; RAV-2
- **Parallélisme** : en même temps que 063, 065, 067, 069, 070… (seul fichier : `feature/fueling/FuelingScreens.kt`).

## Objectif
Trois formes qui se remplissent en tête (la forme pleine = la cible ; elle déborde au-delà), le plan en liste segmentée avec un compteur « − × n + » par produit, « Proposer un plan » en pied de liste et « Enregistrer le plan » en bouton géant.

## Périmètre
- `FuelingScreens.kt` : trois `ShapeGauge` en tête, **qui restent visibles** pendant le défilement du plan ; plan en `SegmentedGroup` avec `ProductIconBadge` (forme du nutriment principal) et `QuantityStepper` ; « Proposer un plan » en pied d'action tonal ; bibliothèque et modèles en listes segmentées ; avertissements du moteur en `InfoBlock` ; premier produit à créer (029) en `EmptyState` ; « Enregistrer le plan » en `FloatingBottomAction` (chargement puis retour).
- **Phrase d'état** de chaque jauge (« Dans la cible », « Manque 500 mL », « 150 mg de trop ») : fonction pure testée en JVM, à partir des états déjà calculés par le moteur (aucune nouvelle tolérance : celle du moteur s'applique).
- Textes nouveaux dans `res/values/strings_fueling_j.xml`.

## Critères d'acceptation
- [ ] CA1 : chaque jauge affiche valeur, cible, icône d'état et phrase.
- [ ] CA2 : « + » ou « − » met à jour les jauges en moins de 300 ms (ENF-9 : recalcul ≤ 100 ms inchangé).
- [ ] CA3 : au-dessus de la cible, la forme déborde et la flèche pointe vers le haut.
- [ ] CA4 : « − » et « + » font 48 dp et sont séparés par le compteur ; descriptions actuelles des boutons conservées.
- [ ] CA5 : à 200 %, jauges en lignes, aucune valeur tronquée.
- [ ] CA6 : plan vide → jauges vides et `EmptyState` (« Ajoute un produit ou laisse-toi proposer un plan ») ; proposition, réinitialisation (046), limite du stock (050), modèles et création d'un premier produit (029) : comportements et tests existants inchangés.
- [ ] CA7 : modifications non enregistrées toujours protégées au retour.

## Tests existants impactés
`FuelingQaTest`, `FuelingDuringSessionTest`, `ProductIconDisplayTest` et les tests de proposition, de stock et de modèles : textes et descriptions conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : plan vide, plan sous la cible, dans la cible, au-dessus, avec avertissement → `docs/captures/066-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Remarque reçue de la revue + QA du ticket 056 (01/12/2026)
Constat sur le thème J (PR #69), écran Ravito actuel, à traiter dans ce ticket (hors périmètre du 056, non corrigé) : la jauge « Sous la cible » s'écrit en `colorScheme.tertiary`, donc en **ambre**, alors que J réserve l'ambre au ravito et donne `below` (jaune `#FFE066` / `#6B5A00`, `palette.belowTarget`) à cet état. De même, « Dans la cible » utilise `colorScheme.primary` (citron en sombre, charbon en clair) au lieu de `inTarget`. Source : `FuelingScreens.kt`, fonction `Gauge` (`GaugeStatus.BELOW` / `IN_RANGE`). Les contrastes restent conformes ; seul le sens des couleurs est faux. À reprendre avec `ShapeGauge` (`InTarget`, `Below`, `Above`).
