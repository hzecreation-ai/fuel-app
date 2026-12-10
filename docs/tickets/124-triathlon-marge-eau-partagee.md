# Ticket 124 — Moteur v12 : marge de 2 % partagée sur tout le triathlon

- **Statut** : À faire
- **Taille** : M
- **Type** : moteur (`:engine`, package `multisport`)
- **Priorité** : **bloquant pour le 085-d4** (triathlon visible) — décision du porteur du 10/12/2026 « viser 2 % sur tout le triathlon », sur recommandation du PO
- **Dépendances** : 123 (moteur v11, perte de poids attendue cumulée)
- **Bloque** : 085-d4
- **Source** : revue du PO du ticket 123 (`docs/revues/2026-12-10-123-po.md`, § 2, choix (b))

## Contexte
Depuis le moteur v11 (ticket 123), la perte de poids attendue est cumulée sur le triathlon (natation sans boisson, T1 et
T2 sans boisson au débit du segment suivant, vélo et course = sueur − eau prévue). Mais l'eau prévue de chaque segment
(`HydrationCalculator`, étape `ALLOWED_FLUID_DEFICIT`) tolère **2 % de perte sur ce segment** : un triathlon de 12 h est
planifié pour ≈ 4 à 5 %, et l'avertissement « perte attendue au-delà de 2 % » s'affiche sur tous les L et XXL, même à
10 °C, et sur la plupart des M. Or l'objectif < 2 % du poids vaut pour l'effort entier **[F]** (Sawka 2007 ; Thomas,
Erdman, Burke 2016) : l'appli ne doit pas prescrire un plan dont elle annonce elle-même qu'il dépasse l'objectif
(principe « prescrire, pas contrôler »), et un avertissement permanent perd sa valeur le jour où il compte (chaleur,
forte sudation).

## Objectif
Répartir **une seule** marge de 2 % du poids sur tout le triathlon, au lieu d'une marge par segment. Seule la répartition
de l'eau du vélo et de la course change ; les séances simples sont inchangées.

## Règle (revue du PO du 10/12/2026)
- Marge du triathlon = 2 % du poids (`hydration.allowedBodyMassLossFraction`) − perte de la natation − perte des
  transitions (T1, T2 : règle du ticket 123, validée par le PO le 10/12/2026 [P]).
- Le reste est réparti entre vélo et course **au prorata de la sueur estimée** de chaque segment **[P]** ; si le reste
  est ≤ 0, vélo et course visent leur plafond.
- Garde-fous inchangés : eau ≤ 80 % de la sueur estimée et ≤ 1 200 mL/h, la limite liée à la sueur passant avant le
  plancher de 300 mL/h. Boire **moins que la perte** reste garanti : aucun risque d'hyponatrémie ajouté **[F]**
  (Hew-Butler 2015 ; Hoffman et Stuempfle 2015).
- Point de vigilance digestif **[P]** : plus d'eau prévue sur la course, l'effort le moins tolérant. Le plafond de la
  course du triathlon (famille `tri-run-cap`) reste appliqué **après** le partage.
- Texte de l'avertissement au niveau du triathlon : clé `engine_warning_expected_loss_above_target_triathlon` (livrée au
  ticket 123), inchangée.

## Critères d'acceptation
- [ ] Marge du triathlon = 2 % du poids − natation − transitions ; reste réparti entre vélo et course au prorata de la
  sueur estimée ; reste ≤ 0 ⇒ vélo et course à leur plafond. Étapes de calcul lisibles par le détail.
- [ ] Garde-fous : sur chaque segment, eau ≤ 80 % de la sueur estimée et ≤ 1 200 mL/h ; la limite liée à la sueur passe
  avant le plancher de 300 mL/h ; eau totale prévue < sueur totale estimée (tests aux bornes).
- [ ] Plafond de la course du triathlon (`tri-run-cap`) appliqué après le partage (test).
- [ ] M et L tempérés (≤ 20 °C, sudation par défaut, 70 kg) : perte cumulée < 2 %, **aucun** avertissement ; XXL chaud
  (30 °C) : toujours averti (tests).
- [ ] Avertissement `EXPECTED_LOSS_ABOVE_TARGET` toujours émis une fois au niveau du triathlon, jamais par segment ;
  règle « avertissement ⇔ perte cumulée > seuil » vérifiée sur chaque succès du corpus.
- [ ] Séances simples inchangées (`cases.jsonl` v12 = v11 à `engineVersion` près, `cmp`).
- [ ] **Version du moteur** incrémentée (v11 → v12), fichier de paramètres figé si un paramètre change, corpus v7 à
  v11 inchangés et verts (exception de rejeu nommée, étroite et justifiée comme au 123).
- [ ] **Corpus multisport régénéré une fois** (`multisport.jsonl` v12) ; pour chaque cas, l'eau de la course **avant /
  après** le partage est visible (README v12 ou champ du corpus) ; familles `tri-cumulative-loss` et `tri-run-cap`
  relues.
- [ ] Couverture `:engine` ≥ 90 %, package `multisport` à 100 % des branches.
- [ ] Appli : l'eau affichée du vélo et de la course du résultat du triathlon est celle du moteur v12 (aucun calcul dans
  l'appli) ; avertissement du triathlon avec le texte du 123.
- [ ] `engine/SOURCES.md` : règle de partage, garde-fous, sources ; limite connue du 123 retirée.
- [ ] Relecture par un diététicien du sport (Q12/R5) avant publication : seuil cumulé, transitions, répartition de la
  marge et eau de la course.

## Hors périmètre
Rattrapage de l'eau de la natation au-delà de la marge (pas de « reboire » ce qui est perdu) ; affichage de la perte par
segment ; tout changement des séances simples.
