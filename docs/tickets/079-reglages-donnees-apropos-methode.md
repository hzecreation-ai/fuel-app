# Ticket 079 — Réglages J (2/2) : mes données, « À propos », « Comment c'est calculé »

- **Statut** : à faire
- **Taille** : S/M
- **Dépendances** : 058
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.14 ; tickets 017, 019 ; HIS-5, INF-2, ENF-4
- **Parallélisme** : en même temps que 077 et 078 (ce ticket possède `DataSettings.kt`, `DataSettingsScreens.kt`, `AboutScreen.kt`, `MethodScreen.kt`, `MethodFacts.kt` ; `Attributions.kt` a reçu la ligne de la police au 057) et que les autres écrans.

## Objectif
Les pages de données et de texte de J : actions d'export, d'import et de suppression claires ; textes longs en `bodyLarge`, pleine largeur de lecture.

## Périmètre
- `DataSettingsScreens.kt`, `DataSettings.kt` : export et import (progression puis message), « Supprimer toutes mes données » en `Danger` avec confirmation.
- `AboutScreen.kt`, `MethodScreen.kt` : `SectionHeader` de J, textes en `bodyLarge`, liens en `accentText`, `InfoBlock` pour les mises en garde.

## Critères d'acceptation
- [ ] CA1 : « Supprimer toutes mes données » n'est jamais citron et demande confirmation ; comportement ENF-4 inchangé.
- [ ] CA2 : textes de santé et de calcul inchangés (comparaison des ressources).
- [ ] CA3 : à 200 %, aucun texte coupé ; les titres de section restent annoncés comme titres.
- [ ] CA4 : attribution Open-Meteo et licence de la police visibles dans « À propos ».

## Tests existants impactés
`DataSettingsScreenTest`, `DataSettingsScreenQaTest`, `DataSettingsQaTest`, `DataSettingsCaptureTest`, tests du 019 : textes conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : mes données, confirmation de suppression, « À propos », « Comment c'est calculé » → `docs/captures/079-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
