# BUG-139 — Accueil : bouton « Démarrer » des lignes en triangle seul

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — demandé par le porteur sur le S25 (02/12/2026)
- **Gravité** : mineure (visuel)
- **Lié à** : 064 (lignes « Cette semaine »)

## Constat
Le bouton « Démarrer » d'une ligne de séance prête est un gros disque citron avec un triangle noir. Le porteur ne l'aime pas.

## Attendu (porteur)
« Inverser : garder l'icône triangle en vert et le reste en noir », soit **le triangle « lecture » citron seul**, sans disque plein (fond de la ligne ou transparent). La cible tactile reste ≥ 48 dp, la description « Démarrer la séance : … » est conservée. Le bouton géant « Démarrer » du bloc héros ne change pas.

## Critères d'acceptation
- [ ] CA1 : sur une ligne de séance prête, seul le triangle citron est visible (pas de disque plein).
- [ ] CA2 : cible ≥ 48 dp, même action, même description.
- [ ] CA3 : contraste du triangle ≥ 3:1 sur le fond de la ligne, en clair (citron sur blanc interdit : olive en clair) et en sombre.

## Réalisation (développeur, 02/12/2026)

- `UpcomingTiles.kt` (`AppRow`) : `FilledIconButton` (disque `primary`) remplacé par un `IconButton` sans fond ; le triangle `ic_play` est teinté `accentText` : **olive `#4A6B00` en clair** (le citron sur blanc n'a pas 3:1), **citron `#C8F03C` en sombre**. Fond : celui de la ligne. Cible 48 dp, même action (`onStart`), même description « Démarrer la séance : … ». Le grand bouton « Démarrer » du bloc héros n'est pas touché.
- Contraste du triangle sur la ligne : ≈ 6:1 en clair (olive sur blanc), ≈ 13:1 en sombre (citron sur `#181C20`), vérifié par test.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.HomeWeekRowsFixTest"` : CA1 en clair et en sombre (rendu réel : la couleur du triangle couvre moins de 30 % de la cible et le fond de la ligne est visible au-dessus du triangle, là où était le disque), CA2 (une seule « lecture », clic → bonne séance, 48 × 48 dp), CA3 (contraste ≥ 3:1 en clair et en sombre).
- Captures : `docs/captures/BUG-137-139-{avant,apres}-{clair,sombre,200}.png` (séance « Tempo 20 min »).

Libellés renommés : aucun. Tests retirés : aucun.

## Revue + QA (02/12/2026)

Verdict : **validé** (PR #97, tête `67284c9`). Détail : `docs/tests.md` §67.
- CA1 : triangle seul, sans disque, clair et sombre (rendu réel mesuré).
- CA2 : 48 × 48 dp à 100 % et 200 % sur 360 dp, même action, description « Démarrer la séance : … » inchangée.
- CA3 : olive `#4A6B00` en clair (≈ 6:1), citron `#C8F03C` en sombre (≈ 13:1). Bouton géant du bloc héros inchangé.
- Aucun bug ouvert. Reste à voir sur le S25 : appui avec gants, triangle olive en plein soleil.
