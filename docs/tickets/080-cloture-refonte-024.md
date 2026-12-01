# Ticket 080 — Clôture de la refonte 024 : nettoyage, contrôle d'ensemble, documentation

- **Statut** : à faire
- **Taille** : S
- **Dépendances** : 056 à 079
- **Réf.** : ticket 024 (critères d'acceptation) ; ADR 009 (J1, J5) ; ENF-10, ENF-11, ENF-12
- **Parallélisme** : aucun (dernier ticket du 024).

## Objectif
Finir proprement : plus de reste de l'ancien thème, garde-fou sans exception, captures complètes, documentation à jour, puis clôture du 024 et dégel du backlog.

## Périmètre
- `FuelPalette` : renommage ou retrait des champs hérités (`surface` → `surfaceContainer`, `outline` → `outlineVariant`, `belowTarget` → `below`, `skeleton`…), une fois qu'aucun écran ne les lit sous l'ancien nom.
- Relevé des composants Material appelés directement dans `feature/` (`Card`, `Button`, `OutlinedTextField`, `FilterChip`…) : chaque reste est soit remplacé par le kit, soit justifié ici.
- Garde-fou 061 : liste d'exceptions **vide**.
- Revue d'originalité (ENF-12) : rien de Bike Fuel, ni des couleurs, logos ou mises en page reconnaissables de Strava ou Garmin Connect ; conclusions notées ici.
- Documentation : `docs/architecture.md` §4 et §7 (thème, kit, barre flottante), `docs/design/principes.md` (renvoi vers les spécifications de J), `docs/tests.md` (tests retirés ou adaptés pendant le 024, avec la raison).
- Captures finales `docs/captures/024-*.png` de tous les écrans, clair et sombre (critère du 024).

## Critères d'acceptation
- [ ] CA1 : garde-fou 061 vert sans aucune exception.
- [ ] CA2 : plus aucun champ hérité dans `FuelPalette` ; `ThemeContrastTest` vert.
- [ ] CA3 : suite complète verte (`spotlessCheck lint test assembleDebug`), aucune régression des tests UI existants (critère du 024).
- [ ] CA4 : captures `docs/captures/024-*.png` de tous les écrans modifiés, en clair et en sombre.
- [ ] CA5 : revue d'originalité faite et notée.

## Captures et validation du porteur
Parcours complet sur le S25 (premier lancement, séance, ravito, horaires, séance en cours, ressenti, historique, produits, réglages), en clair et en sombre. Le porteur prononce la clôture du 024 et le dégel du backlog.
