# Ticket 068 — Séance en cours J (2/2) : frise ondulée et cumuls « réalisé / cible »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : S/M
- **Dépendances** : 067 (même fichier), 059
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`WavyTimeline`), §1.7 (onde fixe), §3.9 ; planche 1 écran 5 ; tickets 015, 037 ; ENF-8
- **Parallélisme** : en même temps que tous les autres tickets d'écran, sauf 067.

## Objectif
La frise de la séance devient une onde : onde citron = temps écoulé, piste plate = reste, perles = prises. Chaque ligne de cumul porte la forme de son nutriment et son état.

## Périmètre
- `feature/live/WavyTimeline.kt` (nouveau, dessin `Canvas`, ≈ 60 lignes) : hauteur 24 dp, trait 4,5 ; perles : faite (citron + coche), sautée (creuse grise + trait), en cours (ambre, 20 dp), à venir (anneau ambre). Position des perles calculée par une fonction pure testée (réutiliser `LiveSessionModel` si elle existe déjà).
- `LiveSessionScreen.kt` : lignes « réalisé / cible » avec `NutrientBadge` d'état (couleur + icône + mot) ; ligne « Eau — À la soif » (badge arche neutre, sans barre) gardée.
- Description d'accessibilité de la frise : « 3 prises faites sur 6, prochaine à 1:20 » (texte, pas de lecture détaillée).

## Critères d'acceptation
- [ ] CA1 : nombre de perles = nombre de prises du plan (test JVM et test Compose sur la description).
- [ ] CA2 : l'onde ne s'anime pas ; elle n'avance qu'avec le temps (aucune animation infinie).
- [ ] CA3 : chaque ligne de cumul porte forme + icône + mot (« OK », « En retard », « À la soif »).
- [ ] CA4 : pause : onde grisée ; prise sautée et prise faite distinguables sans la couleur (coche / trait).
- [ ] CA5 : consommation inchangée : pas de redessin plus d'une fois par seconde (mesure ou relecture documentée, ENF-8).

## Tests existants impactés
Tests de progression de la séance en cours (`LiveSessionScreenTest`, `LiveSessionModel` côté JVM) : inchangés ; la description de la frise s'ajoute.

## Captures et validation du porteur
Captures avant / après : début, milieu avec prises faites et sautées, pause → `docs/captures/068-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)

Branche `feature/068-seance-en-cours-frise-et-cumuls`, partie de `integration/024-vague1` (contient le 067).

### Fait
- **Frise ondulée** `feature/live/WavyTimeline.kt` (nouveau, `Canvas`, 24 dp, trait 4,5) sous le chrono, en mode « en cours » comme en mode « prête » : onde citron jusqu'au temps écoulé, piste plate ensuite, une perle par prise : faite = citron + coche dessinée, sautée **ou manquée** = creuse grise + trait, en cours = ambre plein 20 dp, à venir = anneau ambre 16 dp. En pause, l'onde est grise (CA4).
- **Logique pure** `feature/live/WavyTimelineModel.kt` (nouveau) : positions des perles (horaire ÷ durée prévue, bornées), nature de chaque perle, prises faites, prochaine prise, part écoulée **arrondie au 1/1000 de la séance**.
- **Description de la frise** (une phrase, pas de lecture détaillée) : « 3 prises faites sur 6, prochaine à 1:20 » ; sans prochaine prise : « 6 prises faites sur 6 » ; sans prise : « Aucune prise prévue ».
- **Cumuls** : chaque ligne porte un `NutrientBadge` de 36 dp (forme du nutriment) avec l'icône de l'état, puis libellé, « réalisé / cible » et le mot (CA3). OK = vert + coche, En retard = jaune + flèche vers le bas, **En avance = badge neutre + flèche vers le haut, mot gris** (pas de corail : on prescrit, on ne contrôle pas, et c'était déjà gris avant), À la soif = badge arche neutre avec la goutte, sans barre. La barre sous la ligne est gardée.
- **Mode « prête » (QA du 067, « 0 / 0 g ✓ OK »)** : avant le départ, la section devient « Ta cible pour la séance » et donne les débits (« 80 g/h », « 350 mg/h »), badge neutre, sans état ni barre ; « À la soif » est gardé. Plus aucun « 0 / 0 » ni « OK » avant le départ.
- **Kit (petite modification + test)** : `NutrientBadgeVariant.Neutral` (forme couleur de piste, contenu clair ; montre l'icône d'un état sans sa couleur) et paramètre `NutrientBadge(showStateWord = true)` pour ne pas écrire la légende d'état quand l'appelant l'écrit à côté. Le test de contrastes du kit couvre la nouvelle variante (AA en clair et en sombre).

### CA5 (consommation, ENF-8) — relecture documentée
- Aucune animation : ni `animate*`, ni `InfiniteTransition`, ni horloge de dessin ; « Supprimer les animations » n'a donc rien à couper.
- La route fait déjà avancer l'heure une fois par seconde (inchangé). La frise reçoit un `TimelineState` `@Immutable` comparé par égalité : tant que l'onde reste dans le même pas de 1/1000 (7,2 s pour 2 h, 9 s pour 2 h 30), l'état est identique et le `Canvas` n'est ni recomposé ni redessiné. Donc au plus un redessin par pas, jamais plus d'un par seconde ; en pause, aucun redessin. Testé en JVM (`state changes at most once per thousandth...`).

### Libellés modifiés (`strings_live.xml`)
- `live_state_ok` « ✓ OK » → « OK », `live_state_behind` « ▼ En retard » → « En retard », `live_state_ahead` « ▲ En avance » → « En avance » : le symbole est remplacé par l'icône du badge. Les tests les lisent par leur ressource, rien à changer.
- `live_value_g/ml/mg` : espace insécable (U+00A0) entre le nombre et l'unité ; `LiveSessionScreenTest` (cumuls SEC-5) mis à jour en conséquence.
- Nouveaux textes : `strings_live_cumuls.xml` (description de la frise, « Ta cible pour la séance », débits).

### Tests
- `WavyTimelineModelTest` (JVM, 7) : une perle par prise dans l'ordre (CA1), natures des perles, prises notifiées = en cours, plus de prochaine prise, onde figée en pause et bornée à la fin, pas de changement d'état d'une seconde à l'autre (CA5), bornes et durée nulle.
- `LiveSessionWaveScreenTest` (Compose, 5) : description de la frise (CA1), sautée non comptée en pause (CA4), mot de chaque cumul (CA3), mode « prête » sans « 0 / 0 OK ».
- `KitLiveAdditionsTest` (kit, 4) : `showStateWord`, variante `Neutral`.
- Aucun test retiré.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.live.*" --tests "app.fuel.ui.components.*"`.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.live.LiveSessionWaveCaptureTest"` → `068-apres-{debut,milieu,pause,prete}-{clair,sombre}-100.png` et `-sombre-200.png` ; avant : `068-avant-*.png` (capture du 067).
- Sur le S25 : séance prévue ouverte par « lecture » (cibles en débits, frise vide avec ses perles), démarrer, Pris puis Sauté (coche / trait sur la frise), Pause (onde grise), TalkBack non requis.

### Hypothèses (à confirmer par le PO / le porteur)
- « En avance » en neutre (gris + flèche vers le haut) plutôt qu'en corail « au-dessus » : être en avance sur une cible linéaire n'est pas une alerte.
- Prises manquées (`MISSED`) dessinées comme sautées ; prises notifiées sans réponse dessinées « en cours » comme la prise courante.
- Mode « prête » : débits de la séance plutôt que cumuls à zéro.
- ~~Perles qui se chevauchent sur une longue séance~~ : réglé par BUG-130 (traits fins sous 12 dp d'écart, prise en cours en perle ; `graphicsLayer` sur la frise).

### Fichiers
- Nouveaux : `feature/live/WavyTimeline.kt`, `feature/live/WavyTimelineModel.kt`, `res/values/strings_live_cumuls.xml`, tests `WavyTimelineModelTest`, `LiveSessionWaveScreenTest`, `LiveSessionWaveCaptureTest`, `ui/components/KitLiveAdditionsTest`.
- Modifiés : `feature/live/LiveSessionScreen.kt`, `res/values/strings_live.xml`, `ui/components/NutrientBadge.kt`, `ui/components/NutrientKitModel.kt` (kit, signalé), `LiveSessionScreenTest.kt`.

Build : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` vert. Accord du porteur après installation sur le S25 : à noter ici avant le merge.

## Revue + QA (02/12/2026)

Tête relue `6f19d96`, comparée à `origin/develop`. Détail : `docs/tests.md` §63.

- **Revue** : conforme au §2 (`WavyTimeline` : 24 dp, trait 4,5, quatre perles) et au §3.9 ; logique pure séparée et testée ; aucun ViewModel, moteur ni donnée modifiés ; aucune valeur visuelle en dur ; modification du kit (`Neutral`, `showStateWord`) petite, rétrocompatible, couverte par le test de contrastes. Libellés renommés : tests à jour.
- **CA1** OK, **CA2** OK (aucune animation, « Supprimer les animations » sans objet), **CA3** OK, **CA4** OK sur un plan normal, illisible sur une longue séance (BUG-130), **CA5** OK (≤ 1 changement d'état par seconde, testé pour 10 min, 2 h, 16 h ; nuance : le dessin de la frise est probablement refait avec le chrono chaque seconde car elle partage son calque, §63.1 ; toujours ≤ 1/s).
- **200 % sur 360 dp** : aucun texte coupé ni rogné (tests du 067 relancés, rendu natif) ; cibles ≥ 48 dp ; contrastes AA.
- **Hypothèses** : « En avance » neutre : d'accord (prescrire, pas contrôler) ; manquée = sautée : acceptable, au PO de confirmer ; « prête » avec les débits : d'accord ; chevauchement des perles : BUG-130 pour décision.
- **Bugs** : BUG-129 (perle en cours recouverte par la suivante, plan serré) **corrigé en revue** (perles en cours dessinées en dernier) ; BUG-130 (frise illisible sur une ultra de 16 h à 64 prises) **ouvert, pour décision** PO / designer.
- **Tests ajoutés** : `WavyTimelineQaTest` (4). Build final vert : spotlessCheck, lint, appli 1 515 tests (96 ignorés), données 158 (1), moteur 439, assembleDebug.
- **Verdict** : **favorable au merge**, sous réserve de l'accord du porteur sur le S25 ; BUG-130 à trancher (peut suivre en ticket à part, pas bloquant pour les séances de moins de ≈ 5 h).
