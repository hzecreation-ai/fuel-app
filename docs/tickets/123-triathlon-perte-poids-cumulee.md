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

## Proposition du développeur, à valider par le PO (10/12/2026) — transitions T1 / T2
**Règle appliquée** : une transition compte **sans boisson**, avec la sueur au débit du **segment suivant** (T1 au débit du vélo, T2 à celui de la course), × sa durée. Simple (aucun paramètre nouveau, rien à saisir) et prudente (on court en portant le vélo, on s'habille, souvent au soleil : le débit du segment qui commence est un ordre de grandeur raisonnable ; les négliger sous-estimerait la perte).

Effet chiffré (moteur v11, 70 kg, sudation par défaut, formats préremplis) :

| Cas | T1 + T2 | Perte des transitions | Cumul sans → avec transitions |
|---|---|---|---|
| XXL, 30 °C, 60 % | 8 + 5 min | 107 + 116 = 223 mL | 4,57 % → **4,89 %** (+ 0,32 point) |
| XXL, 30 °C, 60 %, forte sudation | 8 + 5 min | 161 + 174 = 335 mL | 8,76 % → 9,23 % (+ 0,48 point) |
| M, 20 °C, 60 % | 4 + 2 min | 96 mL | 2,27 % → 2,40 % |
| S, 30 °C, 60 % | 3 + 2 min | 110 mL | 1,77 % → 1,93 % |

L'effet (0,1 à 0,5 point) n'est pas négligeable devant un seuil de 2 % : 1/6 de la marge sur un XXL chaud. Il ne fait basculer l'avertissement que près du seuil (S chaud : de part et d'autre selon la durée de T2, cas du corpus `tri-cumulative-loss`).

## Constat du développeur, à trancher par le PO — avertissement quasi systématique sur les formats longs
L'eau prévue de chaque segment (`HydrationCalculator`, inchangé) est calculée pour **tolérer 2 % de perte sur ce segment** (étape `ALLOWED_FLUID_DEFICIT`). Un vélo ou une course long finit donc à ≈ 2 % chacun, et le cumul atteint 4 à 5 % : avec la règle du ticket, l'avertissement apparaît sur **tous** les L et XXL, même à 10 °C, et sur un M dès ≈ 15 °C (70 kg ; au-dessus de 2 % dès l'air par défaut, 20 °C, 50 %). C'est exact (c'est bien la perte attendue en suivant l'appli), mais l'avertissement devient permanent sur ces formats.

Mesures (70 kg, 60 % d'humidité, sudation par défaut) : S 0,96 % (10 °C) à 1,67 % (25 °C) ; M 1,63 % (10 °C), 2,02 % (15 °C), 2,40 % (20 °C), 2,87 % (25 °C) ; L 3,1 à 4,5 % ; XXL 4,2 à 4,9 %.

Piste (hors périmètre de ce ticket, nouvelle version du moteur) : **partager la marge de 2 % entre les segments** (déficit toléré du triathlon réparti au prorata de la sueur estimée) : l'eau prévue du vélo et de la course monterait, toujours ≤ 80 % de la sueur et ≤ 1 200 mL/h (aucun risque d'hyponatrémie ajouté) ; le cumul retomberait sous 2 % pour un M ou un L tempéré, l'avertissement resterait pour un XXL (la part non remplaçable de 20 % de la sueur suffit à dépasser 2 % sur 12 h). Décision du PO attendue avant le 085-d4.
