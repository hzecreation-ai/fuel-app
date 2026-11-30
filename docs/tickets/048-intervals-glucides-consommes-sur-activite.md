# Ticket 048 — Envoyer les glucides consommés dans l'activité Intervals.icu (« CHO In »)

- **Statut** : **version future (V2)** — idée du porteur (30/11/2026), à ne pas planifier pour la V1
- **Taille** : M
- **Dépendances** : 016 (historique, prises « Pris / Pas pris »), 018 et 022 (Intervals.icu), 028 (boisson estimée)

## Idée (porteur)
Une fois la séance terminée et le ravito validé (prises « Pris » / « Pas pris »), l'appli remplit automatiquement, dans **l'activité réalisée** sur Intervals.icu, le champ des **glucides consommés**.

## Ce qu'on sait (recherche du 30/11/2026)
- Les activités Intervals.icu ont deux champs : **« CHO » (`carbs_used`, glucides dépensés, calculés)** et **« CHO In » (`carbs_ingested`, glucides consommés, en grammes)**. Source : [forum Intervals.icu, « Carb utilisation and ingestion on activities »](https://forum.intervals.icu/t/carb-utilisation-and-ingestion-on-activities/78676).
- Le forum indique que des applis peuvent mettre ces champs à jour. Un client tiers de l'API expose `carbs_ingested` sur les activités.
- **Non confirmé** : la documentation officielle de l'API pour l'écriture de ce champ (route, format, droits de la clé).

## À faire le moment venu
1. **Vérification de l'API** (avant tout développement) : route et format exacts pour écrire `carbs_ingested` sur une activité, droits nécessaires de la clé API, limites de débit, et existence éventuelle de champs pour l'eau ou le sodium.
2. **Retrouver l'activité réalisée** liée à la séance prévue : même date et même sport, ou lien événement → activité s'il existe. Prévoir le cas où aucune activité n'est trouvée, et celui où il y en a plusieurs.
3. **Valeur envoyée** : somme des glucides des prises « Pris », plus la boisson estimée au rythme prévu (028). Arrondie au gramme.
4. **Consentement et confidentialité** : c'est la première écriture de l'appli sur le compte du porteur. Il faut une option à activer dans les Réglages, désactivée par défaut, une confirmation avant chaque envoi (ou un envoi automatique si le porteur le choisit), et une mention dans la politique de confidentialité (021).
5. **Robustesse** : hors ligne (envoi différé), erreurs de l'API, clé révoquée, renvoi après une correction des prises (mise à jour et non doublon).

## Critères d'acceptation (à préciser lors de la planification)
- [ ] Vérification de l'API documentée (fiche ou ADR).
- [ ] Envoi de « CHO In » sur la bonne activité, avec confirmation, testable avec une fausse API.
- [ ] Option dans les Réglages, désactivée par défaut ; aucun envoi sans accord.
