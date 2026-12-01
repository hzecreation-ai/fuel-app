# Ticket 078 — Réglages J (1/2) : menu, profil, Intervals.icu, rappels et montre

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 060, 062
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.14 ; tickets 009, 015, 018, 054 (si mergé avant), RAP-2 ; ENF-4, ENF-5
- **Parallélisme** : en même temps que 077 et 079 (ce ticket possède `SettingsScreens.kt`, `IntervalsSettings.kt`, `RemindersSettings.kt`) et que les autres écrans.

## Objectif
Le menu des réglages en listes segmentées par thème, et ses sous-écrans principaux en formulaires de J.

## Périmètre
- `SettingsScreens.kt` : menu en `SegmentedGroup` par thème (icône au trait, titre, valeur actuelle, chevron) ; écran « Profil » (cadre ; les champs viennent de 077).
- `IntervalsSettings.kt` : champs habillés, test de connexion (bouton en chargement, `StatusPill` verte si réussi, `ErrorBanner` avec la cause si échoué), « Déconnecter » en `Danger` avec confirmation.
- `RemindersSettings.kt` (dont « Rappels sur ma montre ») : diagnostic en `StatusPill`, liens vers les écrans système, « Tester un rappel dans 1 min ».

## Critères d'acceptation
- [ ] CA1 : aucune clé ni identifiant affiché en clair.
- [ ] CA2 : chaque ligne du menu ≥ 56 dp ; la dernière n'est pas cachée par la barre flottante.
- [ ] CA3 : une action destructrice n'est jamais citron et demande confirmation.
- [ ] CA4 : diagnostic des rappels : chaque état = couleur + icône + mot.
- [ ] CA5 : textes inchangés ; parcours de connexion, de test et de déconnexion inchangés (tests verts).

## Tests existants impactés
`IntervalsSettingsQaTest`, `IntervalsSettingsViewModelTest` (inchangé), `RemindersSettingsTest`, `ProfileScreenTest`, `SecretBackupRulesQaTest` (inchangé) : textes conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : menu, profil, Intervals.icu (connecté, échec), rappels (tout bon, alarmes refusées), montre → `docs/captures/078-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
