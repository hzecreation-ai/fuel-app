# Ticket 065 — Résultat et détail du calcul (J)

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 059
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.5, §3.6 ; planche 1 écran 2 ; tickets 010, 019, 022, 023 ; CAL-1 à CAL-3, HYD-1
- **Parallélisme** : en même temps que 063, 066, 067, 069, 070… **075 (nouvelle séance) attend ce ticket** : le résultat et le formulaire sont aujourd'hui dans le même fichier.

## Objectif
Le résultat se lit d'un coup d'œil : un « totem » de trois segments, chaque besoin par heure dans sa forme (fleur citron pour les glucides), le total à droite, le conseil dessous, et la paire « Modifier » + « Enregistrer la séance » en bas.

## Périmètre
- **Premier commit, sans changement de comportement** : déplacer `ResultContent`, `DetailContent`, `ValueCard`, `MessageCard`, `StepList` de `feature/session/NewSessionScreens.kt` vers un nouveau `feature/session/ResultScreens.kt` (pur déplacement, relu à part). Ensuite, ce ticket ne touche plus `NewSessionScreens.kt`.
- `ResultScreens.kt`, `IntervalsResult.kt` (bandeaux de source, actions du résultat Intervals.icu, « Calcul en cours ») : adoption de `SegmentedGroup` (totem), `NutrientBadge` (fleur `Hero`, arche et gemme `Tonal`), `InfoBlock` (`Warning` pour chaleur ou plafond, au-dessus du conseil), `ActionPair` flottante (`FloatingBottomAction`).
- Séance déjà enregistrée : paire « Modifier » + « Composer le ravito ».
- Détail du calcul et « Après l'effort et hypothèses » : listes segmentées « libellé — valeur » (valeur `figureXSmall`, alignée à droite), une section par nutriment marquée par son badge 36, hypothèses en `InfoBlock`, pas d'action en bas.
- Textes nouveaux dans `res/values/strings_result_j.xml`.

## Critères d'acceptation
- [ ] CA1 : sur 360 × 780 dp à 100 %, les trois valeurs par heure et les trois totaux sont visibles sans défiler (test Compose sur cette taille).
- [ ] CA2 : unité plus petite que le chiffre ; la fleur est le seul aplat citron hors bouton.
- [ ] CA3 : avertissements (chaleur, plafond, sécurité) au-dessus du conseil, avec icône et texte ; textes de santé inchangés.
- [ ] CA4 : à 200 %, les formes passent à 36 dp et les valeurs s'écrivent en lignes ; aucune valeur tronquée.
- [ ] CA5 : détail du calcul : valeurs alignées à droite en chiffres tabulaires ; un libellé long passe à la ligne sans pousser la valeur hors de l'écran.
- [ ] CA6 : parcours inchangés : enregistrer, modifier, composer le ravito, résultat Intervals.icu direct (tests existants verts).

## Tests existants impactés
`NewSessionFlowTest`, `SessionQaTest`, `IntervalsDirectResultTest`, `IntervalsQaTest`, `Calculating*Test`, `SessionEditScreenTest` : textes conservés ; seuls les libellés renommés par J (listés ici) sont mis à jour.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : résultat manuel, résultat avec avertissement de chaleur, résultat Intervals.icu, détail du calcul → `docs/captures/065-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
