# BUG-207 — Séance de natation en cours : arrêt passé dessiné « sauté » et frise décrite en « prises faites »

- **Statut** : ouvert (09/12/2026, revue + QA du 084-g)
- **Gravité** : mineure — écart à la maquette validée et au principe « l'appli prescrit, ne contrôle pas » ; **latente** (natation masquée, D6)
- **Lié à** : 084-g (CA9, point 5 du designer validé par le porteur), maquette `docs/design/084-natation.md` § 5

## Constat
1. `WavyTimelineModel.silent` (`app/src/main/kotlin/app/fuel/feature/live/WavyTimelineModel.kt`, ligne ~98) dessine un arrêt passé en `PearlKind.SKIPPED` : perle creuse grise **barrée** (le signe « sautée » des autres sports). La maquette demande « **gris plein = heure passée (sans coche)** ».
2. Description de la frise (`WavyTimeline.kt`, ligne ~59, `live_timeline_done`) : « 0 prise faite sur 4, prochaine à 1:30 » pour une séance de natation, alors que rien n'est suivi (vocabulaire de contrôle) ; l'heure est un temps de séance.
3. Liste « Toutes les prises » : l'arrêt à l'état « Maintenant » est libellé « prochaine » (capture `084-g-seance-en-cours-maintenant-clair.png` : carte « Maintenant 09:34 », ligne « 09:34 … prochaine »).

## Étapes
Capture `docs/captures/084-g-seance-en-cours-maintenant-clair.png` (`SwimmingPlanCaptureTest`, 92 min après le départ).

## Attendu
Perle grise pleine sans marque pour un arrêt passé ; description sans « prises faites » (par exemple « 4 arrêts, prochain à 09:34 ») ; ligne de l'arrêt courant « maintenant » (texte à valider par le PO) ou « prochaine » assumé par le designer.

## Obtenu
Perle barrée (⊖) au 1er arrêt ; description « 0 prise faite sur 4 … » ; « prochaine » sur l'arrêt « Maintenant ».

## Piste de correction (développeur)
- `WavyTimelineModel.kt` : ajouter `PearlKind.PASSED` (ou un drapeau) et l'utiliser dans `silent` ; `WavyTimeline.kt` `drawPearl` / `drawTick` : `PASSED` = `drawCircle(palette.onSurfaceVariant, radius, center)` plein, trait court gris en mode serré.
- `WavyTimeline` : description passée en paramètre (ou variante `silent`) sans `live_timeline_done`.
- Test JVM dans `CompanionPlanModelTest` (ou un test de `WavyTimelineModel.silent`) : aucun `SKIPPED` produit.
