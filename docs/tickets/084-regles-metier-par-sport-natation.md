# Ticket 084 — Règles métier propres à un sport (natation, ski de fond) — étude PO

- **Statut** : à faire plus tard — à instruire par le PO, le porteur décide d'ajouter un sport ou non
- **Taille** : M (métier) + S (code une fois 083 fait)
- **Dépendances** : 083 (catalogue des sports)

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 « Estimation de l'effort » et recommandation 2.
Le moteur calcule la même chose pour vélo, course et trail : il n'a aucun moyen d'exprimer une règle propre à un sport. Or en natation on ne mange ni ne boit dans l'eau, la sudation en eau froide diffère, le contenant n'est ni un bidon ni une flasque.

## À instruire (PO)
1. Quels sports ajouter en premier (natation, ski de fond, autre) et sont-ils dans la cible de l'appli ?
2. Pour chacun : prise possible pendant l'effort ? sinon, que prescrire avant / après ? hydratation et sodium (sudation, température de l'eau) ; contenant ; méthode de calcul (effort perçu, puissance).
3. Correspondance avec les types de séances Intervals.icu (`Swim`, `NordicSki`…).

## Critères d'acceptation (à préciser après l'étude)
- [ ] Règles métier écrites dans `docs/besoins.md` et validées par le porteur.
- [ ] Les caractéristiques nécessaires ajoutées au catalogue (083) et transmises au moteur (échéancier, hydratation).
- [ ] Le sport apparaît partout (onboarding, profil, séance, historique, Intervals.icu) avec libellé et icône originale.

## Critères à ajouter (recette PO du 083, 04/12/2026)
- [ ] Un sport peut n'avoir **aucun contenant** (ni bidon ni flasque) : le modèle du catalogue (ADR 010) l'accepte.
- [ ] Si on ne peut ni manger ni boire pendant l'effort, **l'eau et le sodium sont aussi coupés pendant la séance** et prescrits avant et après (prescrire de l'eau pendant une séance de natation serait un risque).
- [ ] La table de sudation à terre **n'est pas réutilisée telle quelle** dans l'eau : valeurs propres à la natation, sourcées.

## Note technique (revue + QA du 111, 08/12/2026) — à trancher par l'architecte avant le 084
`EngineParameters.sportRules` est enregistré avec chaque séance et `DEFAULT` contient une entrée par sport. Dès que `SWIMMING` existera, **toutes** les séances enregistrées (vélo compris) porteront cette clé et deviendront illisibles pour les versions 111 à 083 (rétrogradation, ou import d'un export plus récent) : `SerializationException`, sans plantage (cibles enregistrées utilisées, échéancier `DEFAULT`). Choisir entre une relecture tolérante des clés de sport inconnues et une limite acceptée et documentée. À traiter aussi : affichage d'une séance sans prise pendant (avertissement `CAPPED_AT_SOFT_CAP` alors que `capped = false`, étape `WATER_FLOOR` non nulle, `compositionTargets()` à 0).
