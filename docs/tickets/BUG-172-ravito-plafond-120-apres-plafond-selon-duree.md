# BUG-172 — Ravito : le contrôle « plus que le plafond conseillé » reste à 120 g/h alors que la cible vélo est plafonnée selon la durée

- **Statut** : ouvert, décision du PO (constaté en revue + QA du ticket 097, PR #126, 02/12/2026)
- **Gravité** : mineure (aucune donnée fausse : la jauge glucides passe « au-dessus » ; seule l'alerte de plafond manque et son texte devient ambigu)
- **Lié à** : 097 (hypothèse 2 du développeur), 006 (RAV-2), `CompositionParameters.carbsSoftCapGramsPerHour`, `docs/tests.md` §83

## Constat
Depuis le 097 (moteur v7), la cible vélo est plafonnée selon la durée : 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30 (120 g/h si l'intestin est entraîné). La composition du ravito (`PlanComposer`) garde, elle, un plafond unique de 120 g/h (`CompositionParameters.carbsSoftCapGramsPerHour`) :
- avertissement `PLANNED_CARBS_ABOVE_SOFT_CAP` (« Tu prévois plus de glucides que le plafond conseillé. ») seulement au-delà de 120 g/h ;
- borne des ajouts de la proposition automatique (`carbsCap`) à 120 g/h.

Avant le 097, les deux plafonds valaient 120 g/h : ce que la cible ne pouvait pas dépasser, le plan ne le dépassait pas sans alerte. Désormais, un plan peut dépasser nettement le plafond conseillé pour la durée sans que l'alerte apparaisse, alors que le message `CAPPED_AT_SOFT_CAP` parle du « plafond conseillé pour une sortie de cette durée » : l'utilisateur lit deux « plafonds conseillés » différents.

Même écart déjà présent (avant le 097) en course / trail : matrice ≤ 90 g/h, alerte du plan à 120 g/h.

## Étapes (reproduites par un test jetable au moteur)
1. Vélo, FTP 300 W, 1 h à IF 0,95 : cible 60 g/h (62,8 brut, `CAPPED_AT_SOFT_CAP`).
2. Ravito à la main : 4 gels de 25 g (100 g/h).
3. Ou favori unique de 70 g : la proposition automatique met 70 g (plus proche de 60 que 0).

## Attendu
Un plan au-dessus du plafond conseillé pour la durée (60 g/h ici) déclenche l'alerte « plus que le plafond conseillé » ; la proposition automatique ne le dépasse pas (ou l'annonce).

## Obtenu
- Plan à la main 100 g/h : `warnings = [GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT]`, jauge glucides `ABOVE` (ratio 1,67), **pas** de `PLANNED_CARBS_ABOVE_SOFT_CAP`.
- Proposition avec un favori de 70 g : 70 g/h, jauge `ABOVE`, raison `CARB_TARGET_NOT_REACHED`, pas d'alerte de plafond.
- La proposition automatique reste en pratique proche de la cible (un ajout de plus n'est fait que s'il rapproche de la cible) : le dépassement est borné à moins d'une unité ; le cas net est le plan modifié à la main.

## Recommandation (QA)
Faire porter le plafond de la séance par les cibles de composition : par exemple `CompositionTargets.carbsSoftCapGramsPerHour: Double? = null` rempli avec l'étape `SOFT_CAP` du calcul (vélo : `softCapAt(durée, intestin)` ; course : 90 g/h), et utiliser `min(parameters.carbsSoftCapGramsPerHour, ce plafond)` pour l'alerte `PLANNED_CARBS_ABOVE_SOFT_CAP` et pour `carbsCap`. À trancher :
- métier (PO) : l'alerte doit-elle suivre le plafond de la durée (cohérence du message) ou rester une borne absolue de sécurité à 120 g/h (principe « prescrire, pas contrôler ») ;
- reproductibilité : les séances enregistrées recomposent leur plan avec leurs paramètres ; l'ajout d'un champ facultatif aux cibles ne change pas leur résultat si l'absence vaut « pas de plafond de séance ». Changement de comportement du ravito ⇒ `ENGINE_VERSION` à revoir avec l'architecte.

Correction non triviale (moteur de composition, cibles, appelants dans `:app`) : non faite en QA.
