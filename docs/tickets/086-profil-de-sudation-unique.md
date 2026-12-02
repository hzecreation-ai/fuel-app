# Ticket 086 — Un seul profil de sudation (plantage latent)

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 « Autre écart » et recommandation 3.
`SweatProfile` existe en double, dans `:data` (`Enums.kt:110`) et dans `:engine` (`HydrationParameters.kt:6`). La conversion passe par `valueOf(it.name)` (`SessionCalculator.kt:178`) : si les deux listes divergent un jour, l'appli plante.

## Critères d'acceptation
- [ ] CA1 : une seule énumération, celle du moteur, utilisée par `:data`.
- [ ] CA2 : plus de `valueOf(name)` entre les deux modules.
- [ ] CA3 : profils, séances et exports existants relus à l'identique (DataStore, Room, format 017) ; tests existants verts.
