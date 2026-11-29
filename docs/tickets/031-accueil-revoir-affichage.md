# Ticket 031 — Revoir l'affichage de l'accueil

- **Statut** : en revue (développeur, 29/11/2026, branche `feature/031-accueil`) — demande du porteur (29/11/2026) ; captures à valider par le porteur avant merge
- **Taille** : M
- **Dépendances** : 022/026 (séances Intervals), 023 (cartes « Séances prévues »), 013 (plan de ravito), 032 (icônes des produits)
- **Réf.** : ENF-10, ENF-12, docs/design/principes.md

## Besoin (porteur)
Revoir la présentation de la page d'accueil (hiérarchie, lisibilité, cohérence avec la palette validée et les vignettes du 026).

## Commentaires du porteur
- Quand une séance est **prévue** et que son **plan de ravito est défini**, le bloc de la séance sur l'accueil affiche les **icônes des produits sélectionnés** pour le ravito (ex. 3 icônes gel + 1 boisson + 1 pastille, avec quantités en badge ; « +N » si trop nombreux).
- Les icônes viennent du champ « icône » des produits (ticket 032) ; à défaut, icône du type de produit.

## Critères d'acceptation
- [x] CA1 : bloc de séance prévue avec plan défini ⇒ rangée d'icônes des produits du plan (badge de quantité, « +N » au-delà de 5 icônes) ; sans plan ⇒ invitation « Composer le ravito ».
- [x] CA2 : refonte légère de l'accueil : ordre (séance en cours, séances Intervals en vignettes, séances prévues, accès rapides), espacements et typographie selon `principes.md`, palette appliquée aux éléments encore « provisoires » (« Nouvelle séance », accès rapides).
- [x] CA3 : mode sombre, cibles ≥ 48 dp, aucune régression des tests de l'accueil ; captures `docs/captures/031-*.png`.

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **CA1, icônes du plan** (`feature/home/PlanPreview.kt`, pur + composable) :
  - `PlanPreviews.itemsOf` : éléments du plan enregistré → un produit par clé de plan (`p<id>` / `s<id>`, comme `PlanItem`), dans l'ordre d'ajout, quantités additionnées ; instantané illisible ou quantité nulle, négative ou non finie ignorés.
  - `PlanPreviewItem.badge` : rien pour une unité, « ×3 » pour des unités, **mL** pour une boisson (« 750 mL », règle du 028, même pour un seul contenant).
  - `PlanPreviews.preview` : au plus 5 icônes, puis une pastille « +N » (N = produits restants).
  - `PlanIconsRow` : `ProductIconBadge` (icône choisie au 032, sinon celle du type ; accent du produit) 40 dp, badge de quantité sous l'icône ; rangée non cliquable, un seul nœud lu d'un tenant avec **tous** les produits (« Plan de ravito : Gel citron ×3, Boisson iso 750 mL, … »).
  - `HomeViewModel.planned` remplit `PlannedSession.plan` depuis `details.items` (même flux Room qu'avant, aucune requête de plus).
  - Carte avec plan : rangée d'icônes (repli « Plan de ravito prêt » si aucun produit lisible), « Horaires des prises à recalculer » si besoin, puis « Modifier le ravito » | « Horaires des prises » (même hauteur, ≥ 48 dp). Carte sans plan : « Pas encore de plan de ravito » + invitation **« Composer le ravito »** en bouton plein ambre (tertiary, réservé au ravito), pleine largeur, ≥ 48 dp.
- **CA2, refonte légère** (`HomeScreen.kt`, `UpcomingSection.kt`) :
  - Ordre : (séance en cours : emplacement en tête réservé au ticket 015, non encore codé) → séances Intervals.icu en vignettes (026, inchangées) → séances prévues → modèles → **accès rapides**.
  - « Nouvelle séance » (avec sa phrase d'aide) déplacé du haut de l'écran vers les accès rapides (maquette 022, section C) : bouton plein vert sapin 56 dp ; « Mes produits » / « Mon historique » en tonal `primaryContainer`.
  - Palette validée appliquée aux éléments encore provisoires (bouton plein, tonals, boutons contour et texte des cartes prévues et modèles, « Supprimer » en `error` de la palette).
  - Typo et espacements de `principes.md` : titre d'écran 22 sp Medium, titres de section et de carte 16 sp Medium, 24 dp entre sections, 12 dp entre cartes et dans les cartes, rayon des cartes 16 dp, marges 16 dp.
  - Inchangés : vignettes, « Tout voir » et semaine du 026 ; pré-calcul du 025 (aucune modification du ViewModel hors `plan`).
- **CA3** : mode sombre via la palette ; cibles ≥ 48 dp vérifiées par test ; aucun test existant de l'accueil modifié.
- Textes : `res/values/strings_home.xml`.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*PlanPreviewTest"` (regroupement, ordre, orphelins, éléments illisibles, badges unités / mL / rien, 5 icônes puis « +N »).
- `./gradlew :app:testDebugUnitTest --tests "*HomePlannedCardTest"` (icônes et badges, description d'un tenant, « +2 » au-delà de 5, invitation sans plan ≥ 48 dp, repli « Plan de ravito prêt », ordre Intervals → prévues → accès rapides).
- Non-régression : `*HomeUpcomingScreenTest`, `*SessionEditScreenTest`, `*FuelingScreenTest`.
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*HomeRedesignCaptureTest"` ⇒ `docs/captures/031-accueil-clair.png`, `031-accueil-sombre.png` (2 séances Intervals, une séance prévue avec un plan de 6 produits dont une boisson, une sans plan). Dossier `captures/` ignoré par git (comme les tickets précédents).
- Sur appareil : composer un plan pour une séance prévue, revenir à l'accueil ⇒ icônes et quantités ; séance sans plan ⇒ bouton ambre « Composer le ravito ».
- Vérifications : `spotlessCheck lint test assembleDebug` **BUILD SUCCESSFUL** (app 434 tests, data 63, network 52, engine 316 ; 0 échec).

### Points à valider par le porteur
- Rendu des captures (pas de maquette préalable).
- « Nouvelle séance » n'est plus en tête mais dans les accès rapides, en bas (ordre demandé au CA2 et maquette 022) : avec plusieurs séances prévues, il faut défiler pour l'atteindre.
- Les boissons affichent leur volume en mL dans le badge (quantité du plan, pas un résultat de calcul) ; « +N » compte les produits au-delà de 5 icônes.

## QA (29/11/2026)

Worktree de revue sur `feature/031-accueil` (286bf13). Détail des cas : `docs/tests.md` §18 (QA-AC00 à QA-AC13).

### Résultat
- `spotlessCheck lint test assembleDebug` : **BUILD SUCCESSFUL** avant et après ajout des tests QA (après : app 458 tests dont 8 ignorés, data 63, network 52, engine 316 ; 0 échec). `UpcomingWorkoutsTest`, `IntervalsDirectResultTest`, `IntervalsPickTest` : aucun échec intermittent en 2 exécutions complètes.
- Tests ajoutés : `PlanPreviewQaTest` (8, JVM), `HomePlannedCardQaTest` (10 + 1 `@Ignore` BUG-035, Compose 360 dp), `HomePlanViewModelQaTest` (5, Room en mémoire).

### Critères
- **CA1 — conforme, une réserve** : icônes du plan (icône du 032, sinon du type), badges (rien / « ×3 » / mL pour une boisson même seule), 5 / 6 / 12 produits (aucun « +N » / « +1 » / « +7 »), même produit sur plusieurs lignes additionné, produit supprimé après le plan toujours affiché (instantané), plan vide ou vidé ⇒ invitation « Composer le ravito » ambre ≥ 48 dp, navigation « Modifier / Composer le ravito » et « Horaires des prises » vers la bonne séance. Réserve : **BUG-035** (mineur) — sur un écran de 360 dp, « +N » passe seul sur une 2ᵉ ligne.
- **CA2 — conforme** pour ce qui est codé : ordre Intervals → prévues → modèles → accès rapides (séance en cours : ticket 015, non codé), « Nouvelle séance » en bouton plein vert sapin dans les accès rapides, tonals de la palette, 24 / 12 / 16 dp, cartes 16 dp. Aucune séance prévue : section masquée, accès rapides atteignables.
- **CA3 — conforme, validation porteur à faire** : mode sombre testé (icônes, badges, « +N », boutons), cibles ≥ 48 dp (y compris à 360 dp), aucun test existant de l'accueil modifié ni en échec, captures `031-*.png` régénérées et relues.

### Non vérifié
- Appareil réel / émulateur (largeur réelle du S25, défilement), navigation de bout en bout dans `MainScaffold` (rappels testés, câblage relu), séance en cours (015).

### Verdict QA
**Validé avec réserve** : BUG-035 (mineur, cosmétique) à corriger ou accepter par le porteur avant merge ; captures à valider par le porteur.

## Corrections après revue et QA (développeur, 29/11/2026)
- **BUG-035 corrigé** : rangée d'icônes toujours sur une ligne. Le nombre d'icônes s'adapte à la largeur (`PlanPreviews.fittingCount`, place de « +N » réservée), avec des espaces de 8 dp. Capture `docs/captures/031-accueil-360dp.png`.
- Badge « ×N » au centième (`number(count, 2)`), comme l'écran de composition.
- `PlanPreviews.itemsOf` s'appuie sur `FuelingPlanOps.fromSession`, d'où le même regroupement et les mêmes arrondis que la composition (au mL pour une boisson, au centième sinon). Avant l'appel, les éléments illisibles et les quantités nulles, négatives ou non finies sont écartés : sinon `fromSession` lèverait une exception sur un instantané corrompu et garderait ces quantités.
- Rangée lue d'un tenant par `clearAndSetSemantics { contentDescription = … }`.
- Test ajouté : « Horaires des prises » appelle `onSchedule(id)` de sa séance (`HomePlannedCardTest`).
- L'ambre de « Composer le ravito » est conservé en attendant la décision du porteur.
- `spotlessCheck lint test assembleDebug` : **BUILD SUCCESSFUL**. Résultats : app 461 tests (7 ignorés), data 63 (1 ignoré), network 52, engine 316, 0 échec. Captures 031 clair / sombre régénérées.
