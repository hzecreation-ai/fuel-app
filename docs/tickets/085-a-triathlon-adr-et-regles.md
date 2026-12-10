# Ticket 085-a — Triathlon : ADR 014 validée et règles reportées dans les besoins

- **Statut** : Terminé — en attente de PR (ADR 014 acceptée par le porteur le 09/12/2026)
- **Taille** : S
- **Dépendances** : 084 (natation) et 119 (moteur v9) — fusionnés
- **Parent** : 085

## Objectif
Faire valider par le porteur l'ADR 014 (`docs/decisions/014-seance-multisport-a-segments.md`), faire fixer par le PO les valeurs de `EngineParameters.multisport`, et reporter les règles nutritionnelles du triathlon (apport du PO, fiche 085) dans `docs/besoins.md` (CAL-4).

## Critères d'acceptation
- [x] ADR 014 au statut « acceptée (09/12/2026, validée par le porteur) » ; réponses du porteur aux questions ci-dessous consignées dans l'ADR (contexte, décisions du 09/12/2026).
- [x] `docs/besoins.md` (CAL-4, CA3 à CA12, 09/12/2026) contient les règles : 0 prise en natation (eau libre imposée, sans ravitaillement ni message « accompagnateur »), rattrapage des glucides sur tout le vélo borné par les plafonds (jamais l'eau), premiers glucides 15 min après le début du vélo, pas de rattrapage en course, plafonds par segment et sur le total, T1 et T2 sans prise, format court (≤ 150 min total) à 30–60 g/h, plafond d'eau par segment.
- [x] Valeurs de `EngineParameters.multisport` fixées par le PO, avec leur source et leur statut ([F]/[P]) : section « Valeurs du PO (09/12/2026) ».
- [x] `docs/architecture.md` mis à jour, version 0.32 (§5.2 base 10, §5.4 export format 2 avec ajouts facultatifs, §6.6 moteur v10 multisport et fenêtres par segment, §7 écrans, §9 rappels par segment).

## Valeurs à fixer par le PO (`EngineParameters.multisport`)
Réponses : section « Valeurs du PO (09/12/2026) » ci-dessous.

1. **Délai des premières prises après le début du vélo** (apport du 07/12 : 10–15 min) : une valeur.
2. **Seuil du format court** : durée totale prévue (natation et transitions comprises ?) sous laquelle s'applique 30–60 g/h (apport : 2 h 30) ; seuil strict ou inclus.
3. **Format court** : 60 g/h est un plafond ; 30 g/h est-il un plancher imposé ou seulement indicatif ? Au-dessous de quelle durée de segment (sprint : vélo ~35 min, course ~20 min) ne prescrire aucune prise ?
4. **Durées par défaut de T1 et T2** (préremplies, modifiables), éventuellement par format.
5. **Report natation → vélo** : base du déficit (a : besoin théorique de la natation calculé par le moteur, avant mise à zéro ; b : durée de nage × cible horaire du vélo ; c : autre) ; fenêtre de report (toute la durée du vélo, ou ses N premières minutes) ; eau et sodium reportés ou non (proposition : glucides seulement).
6. **Plafond sur la durée totale** : quel plafond horaire (90 g/h, 120 si intestin entraîné, comme le vélo ?) appliqué à la durée totale.
7. **Fenêtres sans prise** propres à l'enchaînement : fin du vélo (avant T2) et début de la course (proposition : aucune, la fenêtre de fin de 15 min ne s'appliquant qu'à la fin de la course).
8. **T2** : une prise est-elle proposée (gel) et, si oui, comptée dans la course ?
9. **Conseils avant / après du triathlon** : reprendre ceux de la natation (repas 2–3 h avant, verre d'eau, collation 30–60 g dans l'heure avant à partir de 75 min ; boire selon sa soif, repas habituel) ou d'autres ; récupération CAL-3 calculée sur la durée totale (à confirmer).
10. **Durée prise en compte par les tables qui dépendent de la durée** (facteur de remplacement et plafond du vélo, matrice du ressenti, plafond « intestin entraîné ») : durée du segment (proposition, aucun changement de `SessionInput`) ou temps écoulé depuis le départ.

## Questions au porteur
1. **Natation en piscine** dans un triathlon : la proposer, ou imposer l'eau libre ?
2. **Formats préremplis** (Sprint, M, 70.3, Ironman), ou saisie libre seule ?
3. **Sport principal du profil** : ajouter « Triathlon » maintenant ou plus tard ?

Réponses : section « Décisions du porteur (09/12/2026) » ci-dessous.

## Décisions du porteur (09/12/2026)
1. **Natation : eau libre imposée, sans ravitaillement**, aucun choix piscine / eau libre (en piscine aucun ravitaillement n'est calculé : le choix ne servirait à rien). Conséquence (architecte) : température de l'eau et combinaison **ne sont pas saisies** non plus ; elles ne servent qu'à estimer la sueur de la nage, qui ne change aucune consigne en triathlon (ADR 014 § 3) ; `session_segment` n'a donc aucune colonne d'eau.
2. **Formats préremplis** Sprint, M, 70.3, Ironman (durées types de la section « Valeurs du PO »), tout modifiable ; saisie libre possible.
3. **« Triathlon » comme sport principal du profil : plus tard.**
4. **Export : `BACKUP_FORMAT_VERSION` reste 2**, champs facultatifs (remplace le « format 3 » du 07/12).
5. **Rattrapage de la natation réparti sur tout le vélo**, glucides seulement, jamais l'eau (valeurs 5a à 5c du PO).
6. **Format court : durée totale ≤ 150 min**, natation et transitions comprises.

Point technique du PO (fenêtres sans glucides : vélo 15 min au début et rien à la fin, course 10 / 15, alors que `scheduleFor(CYCLING)` donne 10 / 15) : porté par le moteur v10 qui rend les réglages d'échéancier de chaque segment, sans toucher `scheduleFor` (ADR 014 § 2).

## Valeurs du PO (09/12/2026)
Étiquettes : **[F]** fondé sur une source publiée (citée) ; **[P]** choix du projet, à relire par le diététicien avant publication (Q12/R5). Le porteur tranche. Conventions de seuil reprises de la natation (Q3, Q4 du 08/12) : « au-delà » = strictement supérieur.

Sources citées : Jeukendrup A. (2014) *Sports Med* 44 Suppl 1:S25-33 ; Thomas, Erdman, Burke (2016) *MSSE* 48:543-568 ; Kerksick et al. (2017) *JISSN* 14:33 ; Pfeiffer B. et al. (2012) *MSSE* 44:344-351 (apports et troubles digestifs en triathlon longue distance) ; Hew-Butler T. et al. (2015) *Clin J Sport Med* 25:303-320 (hyponatrémie, 3e conférence de consensus) ; Speedy D. B. et al. (1999) *MSSE* 31:809-815 (hyponatrémie en Ironman) ; Sawka M. N. et al. (2007) *MSSE* 39:377-390 (ACSM, hydratation).

| # | Paramètre | Valeur | Statut |
|---|---|---|---|
| 1 | Délai des premières prises de glucides après le début du vélo | **15 min** (eau libre dès le départ du vélo, la piste « boire en continu » du vélo restant active) | [P] |
| 2 | Seuil du format court | **durée totale prévue ≤ 150 min** (natation et transitions comprises) ; seuil **inclus** : à 150 min pile, format court | [F] pour la fourchette, [P] pour le seuil exact |
| 3a | Format court : 30 g/h | **plancher imposé** sur vélo et course, seulement si la durée totale est **> 75 min** ; 60 g/h reste un plafond | [F] fourchette / [P] plancher imposé |
| 3b | Format court : aucune prise | durée totale **≤ 75 min** : aucune prise de glucides prescrite pendant ; segment vélo ou course **≤ 30 min** : aucune prise sur ce segment | [F] (≤ 75 min) / [P] (30 min) |
| 4 | T1 / T2 par défaut (min) | Sprint 3 / 2 ; M 4 / 2 ; 70.3 5 / 3 ; Ironman 8 / 5 ; saisie libre 4 / 2 | [P] |
| 5a | Report natation → vélo : base | **(a)** besoin théorique de la natation calculé par le moteur (règles et matrice de la natation, plafond 60 g/h), avant mise à zéro | [P] |
| 5b | Fenêtre de report | **toute la durée du vélo**, réparti uniformément ; cible horaire du vélo après report ≤ plafond horaire du vélo ; surplus abandonné, signalé s'il dépasse **10 g** | [P] |
| 5c | Eau et sodium | **non reportés** (glucides seulement) | [F] eau / [P] sodium |
| 6 | Plafond sur la durée totale | glucides totaux ≤ plafond horaire × durée totale (transitions comprises), plafond = table selon la durée (`softCapByDurationHours`, ou celle de l'intestin entraîné) **lue sur la durée totale**, ramené à **60 g/h** en format court ; eau : aucun plafond total en plus, plafonds par segment | [F] valeurs / [P] application au total |
| 7 | Fenêtres sans prise | fin du vélo : **0 min** ; début de la course : **10 min** (valeur commune) ; fin de la course : **15 min** (valeur commune) ; aucune autre | [P] |
| 8 | T2 | **aucune prise prescrite** (ni comptée dans la course) | [P] |
| 9 | Avant / après | conseils de la natation repris, sur la durée totale ; collation 30–60 g dans l'heure avant si total ≥ 75 min, **au plus tard 15 min avant le départ** ; après : soif, repas habituel ; récupération CAL-3 **sur la durée totale** | [F] / [P] (15 min) |
| 10 | Durée lue par les tables qui dépendent de la durée | **durée du segment** (aucun changement de `SessionInput`) ; seules exceptions : seuil du format court et plafond total (durée totale, points 2 et 6) | [P] |
| 11 | Plafond des glucides de la **course du triathlon** (décision du porteur du 09/12/2026, recette PO du 085-c, point 3) | **60 g/h** si l'intestin n'est pas entraîné, **90 g/h** s'il l'est (`runCarbCapGramsPerHour`, `trainedGutRunCarbCapGramsPerHour`) ; hors format court (le plafond de 60 g/h du format court s'applique déjà) ; séances de course seule inchangées | [F] ordre de grandeur (60 g/h = limite d'un seul transporteur, Jeukendrup 2014 ; 90 g/h suppose plusieurs sucres et un intestin entraîné) / [P] application à la course après le vélo |

### Justifications
1. **15 min** : sortie de l'eau, passage de l'horizontale à la verticale, fréquence cardiaque haute ; le haut de la fourchette du 07/12 (10–15) laisse le temps de se stabiliser avant le premier gel. L'eau n'est pas bloquée (piste « boire en continu » du vélo). [P], aucune source chiffrée.
2. **≤ 150 min, durée totale** : les fourchettes publiées (30–60 g/h de 1 h à 2 h 30) portent sur la durée de l'**épreuve**, pas d'un segment (Thomas 2016 ; Jeukendrup 2014) [F]. Seuil inclus pour rester cohérent avec Q4 natation (à 150 min pile, on garde le plafond le plus bas) [P].
3. **30 g/h imposé au-delà de 75 min** : un triathlon est une course (intensité élevée) ; la matrice du ressenti donne 15–30 g/h vers 1 h, ce plancher garde le bas de la fourchette publiée (Thomas 2016) [F], son caractère imposé est [P]. **≤ 75 min total** : petites quantités ou rinçage de bouche suffisent (Jeukendrup 2014) [F]. **Segment ≤ 30 min** (course d'un sprint ~ 25 min) : avec la fenêtre de début et celle de fin, il ne reste pas de créneau utile ; on boit selon sa soif [P].
4. Ordres de grandeur observés chez les amateurs (parc à vélo plus grand et tente de change sur Ironman) ; aucune source publiée, d'où [P]. Toujours modifiables.
5. **Base (a)** : le déficit suit la durée et l'intensité réelles de la nage (une natation de 18 min ne crée presque aucun déficit, celle de 1 h 20 d'un Ironman, davantage) ; la base (b) (durée de nage × cible du vélo) surprescrirait et buterait presque toujours sur le plafond. Il n'existe aucune preuve publiée qu'il faille « rattraper » un apport manqué [P]. **Tout le vélo plutôt que le début** : même quantité reportée, sans pic de glucides dans la première heure, au moment où l'intestin sort d'une phase horizontale avec de l'eau avalée (prudence digestive, Pfeiffer 2012) [P] ; cela précise l'apport du 07/12 (« au début du vélo »). **Signal au-delà de 10 g** : évite un avertissement sur presque chaque triathlon [P]. **Eau non reportée** : boire au-delà de la soif pour « rattraper » est le mécanisme de l'hyponatrémie documentée en Ironman (Speedy 1999 ; Hew-Butler 2015) [F] ; le sodium suit l'eau [P].
6. Valeurs déjà publiées et sourcées pour le vélo (Jeukendrup 2014 ; Podlogar & Wallis 2022, voir `engine/SOURCES.md`) [F] ; les lire sur la durée totale répond à la règle « par segment et sur le total » du 07/12 [P]. En pratique, la natation à 0 g fait que ce plafond lie rarement ; il protège surtout contre le report.
7. **Pas de fenêtre en fin de vélo** : un gel dans les dernières minutes du vélo est l'usage courant pour préparer la course (on avale plus facilement assis qu'en courant) [P]. **10 min en début de course** : jambes lourdes, recherche d'allure, digestion plus sollicitée en course (Pfeiffer 2012) [P] ; c'est la valeur commune, aucun nouveau paramètre nécessaire si le moteur la garde.
8. T2 dure 1 à 5 min, mains occupées (chaussures, dossard) ; la dernière prise du vélo joue ce rôle (point 7). Un ajout manuel par l'utilisateur reste possible plus tard (hors 085) [P].
9. Repas riche en glucides 1 à 4 h avant (Thomas 2016 ; Kerksick 2017) [F] ; boire 5–7 mL/kg au moins 4 h avant (Sawka 2007) [F], déjà résumé en « grand verre d'eau au moins 2 h avant » pour la natation. **15 min avant le départ** : la combinaison est fermée et l'échauffement dans l'eau commence [P]. Récupération CAL-3 sur la durée totale : la déplétion du glycogène dépend de toute l'épreuve (Thomas 2016, 1,0–1,2 g/kg/h) [F].
10. **Durée du segment** : plus simple (aucun changement de `SessionInput`) et plus prudent pour la course à pied : sur un Ironman, lire « 10 h écoulées » pour la course pousserait la matrice et le plafond « intestin entraîné » à 120 g/h en courant, au-delà de ce que l'intestin tolère en course (Pfeiffer 2012) [P]. Contrepartie acceptée : la course d'un 70.3 (~2 h) reçoit une cible plus basse que ce que suggère la durée de l'épreuve.

### Formats préremplis (si retenus par le porteur, question 2) — durées types d'un amateur de milieu de classement [P]
| Format | Distances | Natation | T1 | Vélo | T2 | Course | Total |
|---|---|---|---|---|---|---|---|
| Sprint (S) | 0,75 / 20 / 5 km | 18 min | 3 min | 40 min | 2 min | 27 min | 1 h 30 |
| Olympique (M) | 1,5 / 40 / 10 km | 32 min | 4 min | 1 h 15 | 2 min | 52 min | 2 h 45 |
| Half / 70.3 | 1,9 / 90 / 21,1 km | 40 min | 5 min | 2 h 55 | 3 min | 2 h 05 | 5 h 48 |
| Ironman | 3,8 / 180 / 42,2 km | 1 h 20 | 8 min | 6 h 15 | 5 min | 4 h 45 | 12 h 33 |

Conséquence à connaître : avec ces durées, l'**Olympique amateur (2 h 45) n'est pas en format court** (seuil 150 min) ; il suit les règles par segment (vélo 1 h 15 → matrice vers 30–40 g/h), ce qui reste dans 30–60 g/h. Seul un Olympique sous 2 h 30 passe en format court.

### Points à relire par le diététicien (Q12/R5)
- Plancher imposé de 30 g/h en format court (3a) et seuil de 30 min par segment (3b).
- Base et répartition du report (5a, 5b) ; absence de rattrapage de l'eau (5c, à conserver).
- Durée du segment pour la course d'un format long (10) ; plafond de la course du triathlon à 60 / 90 g/h (11, ajouté le 09/12/2026 : course d'un Ironman 88,8 → 60 g/h sans intestin entraîné).
