# BUG-206 — Carte accompagnateur : le total des glucides ne correspond pas à la somme des lignes affichées

- **Statut** : corrigé (09/12/2026, dans le 084-g, corrections après revue ; à vérifier par la QA)
- **Gravité** : mineure — chiffres incohérents à l'écran (aucun effet sur le calcul) ; **latente** tant que la natation est masquée (084-c, D6)
- **Lié à** : 084-g (CA6, carte accompagnateur), maquette `docs/design/084-natation.md` § 4

## Constat
Chaque ligne d'arrêt arrondit ses glucides à l'entier (`SessionFormat.number`, `HALF_UP`), mais le pied « Total : … g de glucides » arrondit la **somme exacte** (`CompanionPlanModel.totals`). Avec des quantités non entières par arrêt, l'accompagnateur lit des lignes dont la somme diffère du total.

## Étapes
Capture `docs/captures/084-g-carte-accompagnateur-reelle-clair.png` (`SwimmingPlanCaptureTest`, eau libre 3 h, plan de la fixture : 4 gels de 25 g et 1 bidon de 500 mL à 60 g/L, soit 130 g et 500 mL) :
1. L'échéancier place 1 gel + 125 mL de boisson à chaque arrêt : 25 + 7,5 = **32,5 g** par arrêt.
2. Chaque ligne affiche « 33 g » (arrondi au-dessus de 32,5).

## Attendu
La somme des lignes affichées égale le total affiché (4 × 33 = 132, ou 4 × 32,5 = 130).

## Obtenu
4 lignes « 33 g », total « 130 g de glucides · 500 mL ». Même écart sur la séance en cours (« Toutes les prises », carte « Prochaine prise »).

## Piste de correction (développeur)
`app/src/main/kotlin/app/fuel/feature/live/CompanionCardScreen.kt` (ligne ~119-125) : calculer le total à partir des **valeurs affichées** (somme des glucides arrondis comme les lignes), ou afficher les lignes avec une décimale quand elles ne sont pas entières (`SessionFormat.number(stop.carbsG, maxDecimals = 1)` : « 32,5 g »). Le second choix garde le total exact : à trancher par le PO (lisibilité au soleil) ; test JVM dans `CompanionPlanModelTest` (somme des lignes = total).

## Note (hors défaut)
L'écart 130 g / 500 mL contre 180 g / 720 mL du résultat 3 h (60 g/h, 240 mL/h) n'est **pas** un défaut : la carte montre le plan **composé** (fixture volontairement en dessous de la cible : 4 gels + 1 bidon), pas la cible du moteur ; la maquette donne 180 g / 720 mL parce qu'elle suppose un plan qui atteint la cible (4 × 45 g, 4 × 180 mL). L'écart à la cible est visible sur « Composer le ravito » (jauges) ; la carte, faite pour l'accompagnateur, ne le montre pas, ce qui est conforme à la maquette.

## Corrections après revue (développeur, 09/12/2026)
Choix : une décimale quand la valeur n'est pas entière (« 32,5 g »), comme le reste de l'appli ; total = somme des valeurs **affichées** (`CompanionPlanModel.shownCarbs` / `shownDrink` / `totals`), donc toujours égal à l'addition des lignes. Carte, carte « Prochaine prise » et « Toutes les prises » utilisent les mêmes valeurs (`CompanionTexts.carbs`). Une carte à glucides décimaux empile ses lignes (sinon « 125 m / L » à 360 dp).
Test : `CompanionPlanModelTest` « BUG-206 - the total is the sum of the lines as shown… » (4 × 32,5 = 130 ; 3 × 10,04 ⇒ lignes 10 g, total 30 g) ; contre-épreuve (total sur les valeurs exactes) rouge. Capture : `084-g-carte-accompagnateur-reelle-clair.png` (4 × 32,5 g, total 130 g).
