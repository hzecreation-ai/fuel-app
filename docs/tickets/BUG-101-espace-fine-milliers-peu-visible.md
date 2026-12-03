# BUG-101 — Google Sans Flex : l'espace fine des milliers (U+202F) se voit à peine (« 1 500 mL » lu « 1500 mL »)

- **Statut** : à faire — décision du designer validée par le porteur (03/12/2026)
- **Gravité** : mineure (aucune erreur de lecture du nombre : le séparateur décimal est la virgule ; c'est un défaut de lisibilité et de conformité au §1.3)
- **Lié à** : `docs/design/024-j-specs.md` §1.3 (« Milliers : espace fine insécable »), tickets 058 à 060 (composant de chiffre), 063 (accueil)

## Étapes
1. Branche 057, accueil avec une séance planifiée et une boisson de 500 mL × 3.
2. Regarder le badge « 1 500 mL » (capture `057-accueil-clair-200-apres.png`, aussi à 100 %).

## Attendu
Les milliers séparés visiblement (§1.3).

## Obtenu
Le format français (`NumberFormat`) produit U+202F. Dans Google Sans Flex, ce caractère fait 225 / 2000 em (environ la moitié de Roboto) : « 1 500 mL » se lit presque « 1500 mL », surtout en graisse 800.

## Pourquoi pas corrigé au 057
Le fichier de police ne doit pas être modifié (ADR 009 J2) et le caractère vient du format de la langue, partagé par tous les écrans. Remplacer U+202F partout serait un changement transversal sans maquette.

## Pistes (designer)
- Dans le composant de chiffre du kit (058 à 060) : remplacer U+202F par U+00A0 (espace insécable normale, plus large) à l'affichage, ou ajouter un `letterSpacing` local autour du séparateur.
- Ou accepter le dessin de la police (ne rien faire) et retirer la phrase du §1.3.

## Suite (développeur, ticket 059, 01/12/2026)
Première piste appliquée dans les chiffres du kit de 059 (`NutrientBadge`, `ShapeGauge`) : U+202F remplacée par U+00A0 à l'affichage (`NutrientKit.widenThousands`, testé). Les écrans qui adoptent ces composants en profitent ; les autres textes ne changent pas. Statut du bug à décider par le designer après la revue de 059.

## Décision du designer (03/12/2026)
**Solution retenue : généraliser l'espace insécable normale U+00A0 comme séparateur des milliers, posée à la source par le formateur commun.** Ni U+202F (trop étroite dans Google Sans Flex : on lit « 1500 »), ni `letterSpacing` local (dépend du style et du composant, invisible hors du kit), ni « ne rien faire » (en plein effort, « 1500 mL » contre « 150 mL » se confondent d'un coup d'œil : le séparateur visible aide à compter les chiffres).

### Règle exacte
1. **Quels nombres** : toute quantité affichée en lecture (texte, badge, jauge, total, étape de calcul, écart, historique), quelle que soit l'unité (mL, mg, g, kcal, kJ, W, m…).
2. **Seuil** : dès **1 000** (valeur absolue ≥ 1 000 de la partie entière) : « 1 000 », « 1 500 », « 12 345 ». En dessous, aucun séparateur (« 750 », « 999 »). Groupes de trois chiffres, partie entière seulement ; la partie décimale n'est jamais groupée (« 1 234,5 »).
3. **Caractère** : U+00A0 (espace insécable) entre les groupes. Jamais U+202F, U+2009 (sécable) ni U+2007 (espace de chiffre : trop large avec `tnum`).
4. **Entre le nombre et son unité** : U+00A0, inchangé (« 1 500 mL »).
5. **Exceptions (aucun séparateur)** : heures et durées (« 1:05 », « 1 h 05 »), dates et années, numéros et identifiants, et **champs de saisie** pendant la frappe (le coureur tape « 1500 » ; on n'insère rien sous le curseur). Une fois le champ quitté, la valeur reprise en lecture ailleurs suit la règle.
6. **Où** : un seul endroit. `SessionFormat.number` fixe explicitement le séparateur de groupe à U+00A0 (`DecimalFormatSymbols(Locale.FRANCE).apply { groupingSeparator = ' ' }`), au lieu de dépendre du CLDR (U+202F sur Android récent comme sur la JVM des tests, U+00A0 sur d'anciens Android : le rendu serait variable). `IntervalsStepFormat.number` utilise le même réglage (ou délègue). Aucun autre `NumberFormat` ne doit être créé pour l'affichage.
7. `NutrientKit.widenThousands` reste (idempotent, filet de sécurité pour une chaîne venue d'ailleurs) mais ne doit plus être nécessaire : le développeur peut le garder tel quel.

### Écrans concernés (là où un nombre peut atteindre 1 000)
Accueil (badges et aperçu du plan : eau en mL, sodium en mg), plan / composition (jauges, cibles, écarts), séance en cours (quantités de la prochaine prise, totaux), résultat (fleur, totaux, étapes de calcul : kJ, kcal, mL de sueur, mg de sodium), historique (jauges réalisé / estimé), détail d'une séance Intervals.icu (W, mètres sous 1 km), profil en lecture (concentration en sodium, volumes).

### Critères d'acceptation
- CA1 — `SessionFormat.number(1500.0)` vaut exactement `"1 500"` ; `number(12345.0)` vaut `"12 345"` ; `number(1234.5, 1)` vaut `"1 234,5"` ; `number(999.0)` vaut `"999"` ; `number(-1500.0)` vaut `"-1 500"` (test JVM).
- CA2 — Aucune chaîne produite par `SessionFormat` ou `IntervalsStepFormat` ne contient U+202F ni U+2009 (test JVM sur un échantillon 0 à 1 000 000).
- CA3 — `IntervalsStepFormat.target` d'une cible de 1 200 W rend `"1 200 W"`.
- CA4 — Un test Compose sur l'accueil (boisson de 500 mL × 3) trouve le texte « 1 500 mL » écrit avec U+00A0 aux deux endroits ; idem pour un total du résultat ≥ 1 000.
- CA5 — Recherche dans `app/src/main` : un seul formateur de nombres pour l'affichage (`SessionFormat`, plus le réglage partagé utilisé par `IntervalsStepFormat`) ; aucun `NumberFormat` ou `"%,d"` ailleurs.
- CA6 — Les champs de saisie n'insèrent aucun séparateur pendant la frappe (saisir « 1500 » donne « 1500 » dans le champ).
- CA7 — Heures (« 1:05 »), durées (« 1 h 05 ») et dates inchangées.
- CA8 — Contrôle visuel sur S25, clair et sombre, police à 100 % et 200 % : « 1 500 mL » de l'accueil et le total du résultat montrent un blanc nettement visible entre « 1 » et « 500 » (capture avant / après jointe à la PR).

### Reste au développeur
Régler le séparateur dans `SessionFormat.number` et `IntervalsStepFormat.number` ; vérifier qu'aucune quantité ≥ 1 000 n'est affichée par `toString()` ou un gabarit `%d` sans passer par le formateur ; mettre à jour les tests qui attendent U+202F (ex. `EngineStringsTest` lignes 76 et 83, qui fabriquent l'attendu avec `"%,d"`) ; captures du CA8. `docs/design/024-j-specs.md` §1.3 est mis à jour en conséquence.

## Validation du porteur (03/12/2026)
Décision du designer validée : U+00A0 comme séparateur des milliers dès 1 000, posée dans le formateur commun.
