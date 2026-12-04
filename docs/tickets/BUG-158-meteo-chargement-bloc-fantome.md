# BUG-158 — Météo : pendant la récupération, un bloc vide en forme de bouton apparaît

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — vu par le porteur sur le S25 (02/12/2026, « Modifier la séance »)
- **Gravité** : mineure (visuel)
- **Lié à** : 075 (bloc météo J)

## Constat
Après un appui sur « Récupérer la météo », le bouton passe à « Récupération de la météo… » (grisé) et un **second bloc vide de la même forme que le bouton** s'affiche dessous (ligne fantôme de chargement). On dirait un deuxième bouton vide.

## Attendu
- Pendant la récupération, un seul élément : le bouton en état de chargement (indicateur + « Récupération de la météo… »).
- Pas de ligne fantôme en forme de bouton. Si un repère de chargement est gardé, il prend la forme de ce qui va s'afficher (les deux champs Température / Humidité), pas celle d'un bouton.
- Aucun saut de mise en page quand la météo arrive.

## Critères d'acceptation
- [x] CA1 : pendant la récupération, aucun bloc vide en forme de bouton.
- [x] CA2 : bouton en chargement lisible (contraste AA), cible ≥ 48 dp. — cible vérifiée ; contraste : état désactivé du kit gardé à la demande du porteur, voir « Points à signaler ».
- [x] CA3 : test Compose de l'état « chargement » ; capture avant / après.

## Décision du porteur (02/12/2026)
« Pas besoin d'un chargement, le bouton grisé actuel est suffisant. » Pendant la récupération : **uniquement** le bouton grisé « Récupération de la météo… » tel qu'il était, **aucun** repère de chargement en plus (ni ligne fantôme, ni forme des champs, ni indicateur dans le bouton). L'attendu « indicateur + libellé » est donc abandonné.

## Correction
**Fait**
- `feature/session/WeatherSection.kt` : suppression de `LoadingBlock(rows = 1)` sous le bouton (et de son import) ; KDoc mise à jour. Le bouton reste inchangé : grisé (`enabled = false`), libellé « Récupération de la météo… ».
- Kit inchangé (`LoadingBlock`, `FuelButton`) : les autres usages ne bougent pas.
- Pas de saut de mise en page : les champs Température / Humidité restent affichés sous le bouton pendant la récupération ; seul le libellé du bouton change.

**Tests** (`app/src/test/kotlin/app/fuel/feature/session/SessionFormJScreenTest.kt`)
- `weather loading disables the button and shows a ghost line` **remplacé** (il exigeait la ligne fantôme, contraire au correctif) par :
  - `BUG-158 CA1 …` : bouton inactif, aucun nœud « Chargement en cours », aucun indicateur de progression, champs affichés ;
  - `BUG-158 CA2 …` : bouton « Récupération de la météo… » affiché, hauteur ≥ 48 dp ;
  - `BUG-158 nothing moves …` : position du champ Température identique avant, pendant et après la récupération.
- Captures (dossier ignoré par git) : `docs/captures/BUG-158-meteo-chargement-{clair,sombre,clair-200,sombre-200}-{haut,bas}-{avant,apres}.png` (avant : second bloc vide sous le bouton ; après : bouton seul).

**Comment tester**
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.SessionFormJScreenTest"`
- Sur téléphone : « Modifier la séance » (ou « Nouvelle séance ») avec une heure de départ → « Récupérer la météo » : seul le bouton grisé « Récupération de la météo… » s'affiche, pas de second bloc dessous.

**Points à signaler**
- CA2 contraste : le bouton est en état **désactivé** du kit (38 % d'opacité, §2), comme avant et selon la décision du porteur ; les composants inactifs sont exemptés de l'exigence de contraste WCAG. Le libellé reste lisible sur les captures (clair et sombre). Pas de changement de couleur fait ici.
- `docs/design/024-j-specs.md` §3 (formulaire de séance) disait « météo en chargement (ligne fantôme) » : corrigé en revue + QA.
- Aucun libellé renommé.

## Revue + QA (02/12/2026)
- **Revue** : diff minimal et correct (`LoadingBlock` et son import retirés de `WeatherSection.kt`, KDoc à jour, kit intact). Ancien test remplacé à juste titre : il exigeait la ligne fantôme ; les 3 nouveaux tests couvrent CA1, CA2 et l'absence de saut (ce dernier aurait échoué avant le correctif).
- **QA** : CA1, CA2 (cible ; contraste = état désactivé exempté, lisible sur les captures), CA3 : OK. Captures après relues (clair, sombre, 200 %) : bouton grisé seul, champs dessous. Pas de régression : échec / hors ligne, saisie manuelle, BUG-054, BUG-019 / BUG-033. Détail : `docs/tests.md` §75.
- `docs/design/024-j-specs.md` §3 mis à jour (« ligne fantôme » retirée).
- Suite complète verte (1785 tests, 0 échec). Non vérifié : S25.
- Aucun bug ouvert. **Verdict : OK pour merge.**
