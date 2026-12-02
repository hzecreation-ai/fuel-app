# BUG-118 — Résultat Intervals.icu : le nom de la séance est écrit deux fois

- **Statut** : corrigé (developpeur, 02/12/2026, branche `feature/065-resultat-et-detail-du-calcul`, PR #81) — constaté en revue + QA du ticket 065 (PR #81)
- **Gravité** : mineure (cosmétique ; à 200 % le doublon coûte trois lignes et repousse le totem sous l'action)
- **Lié à** : ticket 065, ticket 022 (bandeau « Depuis Intervals.icu »), chaîne `result_from_intervals`

## Étapes
1. Branche 065, ouvrir le résultat d'une séance Intervals.icu nommée « Sortie longue des cols ».
2. Captures `065-resultat-intervals-clair-apres.png` et `065-resultat-intervals-clair-200-apres.png`.

## Attendu
Le nom n'apparaît qu'une fois : le 065 l'a mis en titre (`headlineSmall`), le bandeau de source n'a plus besoin de le répéter.

## Obtenu
Titre « Sortie longue des cols », puis bandeau « Depuis Intervals.icu · Sortie longue des cols · sam. 1 juin 9:30 ». À 200 % sur 360 dp, le titre (2 lignes) + le bandeau (3 lignes) font que seul le segment des glucides reste visible au-dessus de la paire d'actions.

## Piste
Bandeau de source sans le nom (« Depuis Intervals.icu · sam. 1 juin 9:30 ») : nouvelle chaîne dans `strings_result_j.xml`, `result_from_intervals` gardé pour les autres usages. Tests `IntervalsDirectResultTest` à adapter si le texte du bandeau y est vérifié.

## Décision du PO (02/12/2026)

**Garder le nom en titre, le retirer du bandeau** (piste retenue telle quelle). Le titre est ce que le sportif reconnaît (« c'est bien ma sortie de samedi ») ; le bandeau ne sert qu'à dire d'où vient la séance et quand elle a lieu. La ligne gagnée laisse de la place aux avertissements de santé remontés par BUG-117.

## Critères d'acceptation de la correction
1. Résultat d'une séance Intervals.icu nommée « Sortie longue des cols » : le nom apparaît exactement une fois à l'écran (titre `headlineSmall`) ; test Compose sur le nombre de nœuds contenant ce texte.
2. Le bandeau de source affiche « Depuis Intervals.icu · sam. 1 juin 9:30 » (logo conservé), via une nouvelle chaîne dans `strings_result_j.xml` ; `result_from_intervals` n'est pas modifiée (autres usages intacts).
3. Séance Intervals.icu sans nom : le titre retombe sur le sport (comme la saisie manuelle) et le bandeau reste « Depuis Intervals.icu · <date> » ; aucun séparateur vide (« ·  · »).
4. À 200 % sur 360 dp : le bandeau tient en 2 lignes au plus pour l'exemple ci-dessus ; aucun texte tronqué.
5. `IntervalsDirectResultTest` et `IntervalsQaTest` verts (textes adaptés si besoin, aucun test retiré) ; captures `065-resultat-intervals-*-apres.png` régénérées.

## Correction (developpeur, 02/12/2026)
- Nouvelle chaîne `result_j_from_intervals` (« Depuis Intervals.icu · %1$s ») dans `strings_result_j.xml` ; `result_from_intervals` inchangée. Bandeau : logo + « Depuis Intervals.icu · sam. 1 juin 9:30 ».
- Titre : nom de la séance s'il existe (non vide), sinon le sport ; dans ce cas le sous-titre est la durée seule (pas de sport répété).
- Tests : critère 1 `BUG-118 the session name is written once, the banner gives source and start` (`ResultScreenTest`, un seul nœud contenant le nom) ; critères 2 et 3 `BUG-118 without a name the sport is the title and the banner has no empty part` ; critère 4 `BUG-118 at 200 percent the source banner fits in two lines and no text is cut` (`ResultScreenQaTest`, rendu natif) ; critère 5 `IntervalsDirectResultTest` adapté (titre « Sortie longue Z2 » + bandeau « Depuis Intervals.icu · »), `IntervalsQaTest` vert, aucun test retiré. Captures `065-resultat-intervals-*-apres.png` régénérées.
