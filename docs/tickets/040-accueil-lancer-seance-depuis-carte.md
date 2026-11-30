# Ticket 040 — Accueil : lancer une séance prévue depuis sa carte (icône « lecture »)

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : S
- **Dépendances** : 015 (séance en cours, `LiveSessionController.start`), 031 (cartes « Séances prévues »), 014 (horaires des prises)

## Besoin (porteur)
Sur l'accueil, la carte d'une **séance prévue dont le plan de ravito est défini** doit permettre de **lancer la séance directement**, grâce à une **icône « lecture » (▶) en haut à droite de la carte**.

## Critères d'acceptation
- [ ] CA1 : icône ▶ en haut à droite de la carte, cible ≥ 48 dp, libellé « Démarrer la séance », uniquement sur une séance prévue avec un plan défini. Le logo d'origine Intervals.icu, aujourd'hui à cet endroit, est déplacé à côté du titre ou dans la ligne d'information, sans être supprimé.
- [ ] CA2 : un appui démarre la séance, comme « Démarrer la séance » depuis les horaires (015) : autorisation des notifications sur Android 13+, rappels programmés, ouverture de l'écran Séance en cours.
- [ ] CA3 : si les horaires des prises ne sont pas encore enregistrés, ils sont générés automatiquement avec l'intervalle par défaut avant le démarrage, comme le ferait l'écran Horaires. Sinon, ce sont les horaires enregistrés qui servent.
- [ ] CA4 : si une autre séance est déjà en cours, pas de second démarrage : message clair avec un accès à la séance en cours.
- [ ] CA5 : pas d'icône ▶ sur une séance sans plan (l'invitation « Composer le ravito » reste), ni sur une séance passée, ni sur une séance déjà en cours.
- [ ] CA6 : tests (icône visible ou masquée selon le cas, démarrage avec et sans horaires enregistrés, séance déjà en cours) ; captures `docs/captures/040-*.png`.
