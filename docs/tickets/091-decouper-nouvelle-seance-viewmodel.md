# Ticket 091 — Découper le ViewModel « Nouvelle séance »

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : M
- **Priorité** : 3
- **Dépendances** : 087 conseillé avant

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 points 3 et 4, recommandation 8.
`NewSessionViewModel` : 854 lignes, 12 paramètres de constructeur (dont 6 facultatifs nullables pour les tests), 4 responsabilités (formulaire, météo, liste Intervals.icu, enregistrement / modification / suppression). `save` (l. 546-598) contient un vrai cas d'usage (remise à zéro de l'échéancier, séance supprimée ou démarrée entre-temps, recréation).

## Critères d'acceptation
- [ ] CA1 : météo et liste Intervals.icu extraites dans des contrôleurs dédiés, testés seuls.
- [ ] CA2 : l'enregistrement devient un cas d'usage pur (par exemple `SaveSessionCalculation`), testé seul.
- [ ] CA3 : plus de dépendances nullables « pour les tests » dans le constructeur.
- [ ] CA4 : aucun changement visible ; tests existants verts sans changement de comportement.
