# Ticket 042 — Ressenti : digestion illustrée par les mêmes émoticônes que l'effort et la forme

- **Statut** : en revue — branche `feature/042-digestion-emoticones` ; captures à valider par le porteur (demande du 30/11/2026)
- **Taille** : S
- **Dépendances** : 034 (ressenti en 3 questions)

## Besoin (porteur)
Sur la page de ressenti, les icônes de la question **digestion** (estomac avec des ondes) sont remplacées par **les mêmes émoticônes (visages)** que celles des questions effort et forme, pour une page homogène.

## Critères d'acceptation
- [x] CA1 : les 4 niveaux de digestion (« Rien à signaler », « Gêne légère », « Gêne marquée », « J'ai dû ralentir ou m'arrêter ») utilisent des visages du même style que l'effort et la forme : trait, tête « galet », vert sapin. L'expression va de serein à mal en point, sans rouge ni visage alarmant. On réutilise les dessins existants de la forme (`ic_feeling_form_*`) quand l'expression convient ; sinon on crée un visage dans le même style.
- [x] CA2 : même rendu dans la fiche de séance et la liste de l'historique (016/034). Les anciens ressentis (« ancienne échelle ») restent sans émoticône.
- [x] CA3 : les dessins d'estomac (`ic_feeling_digestion_*`) devenus inutiles sont supprimés.
- [x] CA4 : libellés, cibles, disposition adaptative (BUG-050) et tests inchangés ou adaptés ; captures `docs/captures/042-*.png` en clair et en sombre.

## Réalisation (développeur)
- La digestion reprend les visages de la forme (`ic_feeling_form_*`), dont les expressions conviennent ; aucun nouveau dessin :
  | Niveau digestion | Visage repris |
  |---|---|
  | 1 « Rien à signaler » | `ic_feeling_form_4` (sourire franc) |
  | 2 « Gêne légère » | `ic_feeling_form_3` (neutre, bouche droite) |
  | 3 « Gêne marquée » | `ic_feeling_form_2` (yeux fatigués, coins de la bouche vers le bas) |
  | 4 « J'ai dû ralentir ou m'arrêter » | `ic_feeling_form_1` (tête penchée, bouche ondulée) |
- Même teinte vert sapin (`FeelingIcon`), ni rouge ni visage alarmant. Formulaire, fiche et liste passent tous par `FeedbackScale.iconRes` : rendu identique partout. L'ancien confort digestif (« ancienne échelle ») reste sans émoticône (inchangé).
- `ic_feeling_digestion_1..4.xml` supprimés ; commentaires des dessins `ic_feeling_form_1..4` complétés.
- Libellés, cibles, disposition adaptative (BUG-050) et tutoiement : inchangés (aucun changement d'écran).
- Point à noter : une même émoticône sert désormais à deux questions (forme et digestion). La règle du 034 « aucune émoticône partagée entre deux questions » est levée pour la digestion seulement ; effort et forme restent distincts.

### Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/history/FeedbackScales.kt` (icônes de la digestion, KDoc)
- `app/src/main/kotlin/app/fuel/feature/history/FeelingViews.kt` (KDoc)
- `app/src/main/res/drawable/ic_feeling_form_1..4.xml` (commentaires) ; `ic_feeling_digestion_1..4.xml` supprimés
- `app/src/test/kotlin/app/fuel/feature/history/FeedbackScalesTest.kt` (correspondance digestion → visages, unicité effort/forme)
- `app/src/test/kotlin/app/fuel/feature/history/HistoryCaptureTest.kt` (captures renommées `042-*`)

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` : vert.
- Captures (non versionnées) : `FUEL_CAPTURES_DIR=<chemin>/docs/captures ./gradlew testDebugUnitTest --tests "*HistoryCaptureTest"` → `042-ressenti-*`, `042-ressenti-rempli-*`, `042-fiche-*`, `042-fiche-ancien-*`, `042-liste-*`, en `-clair` et `-sombre`.
- Sur appareil : terminer une séance, vérifier les 4 visages de la digestion dans le formulaire, puis dans la fiche et la liste de l'historique.
