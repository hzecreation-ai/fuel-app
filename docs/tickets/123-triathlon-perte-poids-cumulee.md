# Ticket 123 — Moteur : perte de poids attendue cumulée sur le triathlon

- **Statut** : À faire
- **Taille** : M
- **Type** : moteur (`:engine`, package `multisport`)
- **Priorité** : **bloquant pour le 085-d4** (triathlon visible) — décision du porteur du 10/12/2026, sur recommandation du PO
- **Dépendances** : 085-c (moteur v10, fusionné)
- **Bloque** : 085-d4
- **Source** : revue du PO des points du 085-d1, point 4, § « Risque santé à traiter avant 085-d4 » (`docs/revues/2026-12-10-085d1-po-points.md`)

## Contexte et risque
`EXPECTED_LOSS_ABOVE_TARGET` (perte de poids attendue au-delà de l'objectif de 2 % du poids) est calculé aujourd'hui **par segment** (`HydrationCalculator`, appelé par `SessionEngine` pour le vélo et la course). La perte n'est pas cumulée sur le triathlon : natation sans boisson, puis déficit du vélo, puis déficit de la course. Sur un L ou un XXL à la chaleur, chaque segment peut rester sous 2 % alors que le cumul le dépasse : l'appli n'avertit pas, alors qu'elle avertit pour une séance simple de même durée. Objectif < 2 % du poids **[F]** (Sawka 2007 ; Thomas, Erdman, Burke 2016).

## Objectif
Calculer dans le moteur la perte de poids attendue **cumulée** du triathlon (somme des pertes attendues des segments, natation comprise, rapportée au poids) et émettre l'avertissement au niveau du résultat du triathlon (`MultisportResult`), au lieu de par segment. Le calcul reste dans le moteur, jamais dans l'appli.

## Critères d'acceptation
- [ ] Perte attendue de chaque segment (mL) = sueur estimée − eau prévue, la natation comprise (aucune boisson pendant la nage) ; transitions : à trancher par le PO (négligées ou comptées au taux du segment suivant), documenté dans `engine/SOURCES.md`.
- [ ] Perte cumulée (% du poids) = somme des pertes des segments / poids ; exposée dans `MultisportResult` (champ et étape de calcul lisibles par le détail).
- [ ] `EXPECTED_LOSS_ABOVE_TARGET` émis **une fois**, au niveau du triathlon, si la perte cumulée dépasse le seuil des paramètres (2 %) ; plus jamais par segment (retiré des avertissements des segments vélo et course, comme ceux de la natation).
- [ ] Tests aux bornes : cumul juste sous le seuil (pas d'avertissement), juste au-dessus (avertissement) ; cas où chaque segment est sous 2 % mais le cumul au-dessus (avertissement : le cas du risque) ; natation seule au-dessus impossible à ignorer.
- [ ] Séances simples inchangées (corpus `cases.jsonl` produit identique).
- [ ] **Version du moteur** incrémentée (v10 → v11), `parameters-v10.json` figé avant la modification, corpus v7 à v10 inchangés et verts.
- [ ] **Corpus multisport régénéré une fois** (`multisport.jsonl` v11), nouvelle famille de cas sur la perte cumulée (L et XXL à la chaleur, sudation forte), règle « avertissement ⇔ perte cumulée > seuil » vérifiée sur chaque succès.
- [ ] Couverture `:engine` ≥ 90 %, package `multisport` à 100 % des branches.
- [ ] Appli : le résultat du triathlon affiche l'avertissement du niveau triathlon (une seule fois) ; `TriathlonResultModel.warnings` lit le nouvel emplacement (test).
- [ ] Relecture par un diététicien du sport (Q12/R5) du seuil cumulé avant publication.

## Hors périmètre
Rattrapage de l'eau de la natation sur le vélo (l'eau n'est pas reportée, ticket 085-c) ; affichage de la perte par segment.
