# Ticket 041 — Tutoiement dans toute l'appli

- **Statut** : à faire — décision du porteur (30/11/2026)
- **Taille** : S/M
- **Dépendances** : à lancer une fois fusionnés les tickets en cours (034, 036, 040), pour limiter les conflits sur les fichiers de textes

## Besoin (porteur)
« On tutoie partout. » Le formulaire de ressenti (034) tutoie déjà, mais le reste de l'appli vouvoie. Tous les textes visibles passent au **tutoiement**.

## Critères d'acceptation
- [ ] CA1 : tous les textes de `app/src/main/res/values/*.xml` (chaînes et pluriels) sont au tutoiement : « tu, te, ton, ta, tes », impératifs à la 2ᵉ personne du singulier (« Choisis », « Vérifie »…). Ils restent courts et naturels, sans changer le sens.
- [ ] CA2 : mêmes règles pour les textes des notifications (≤ 40 caractères, 015), de l'avertissement santé, des pages d'aide (Rappels & batterie, montre/compteur) et des messages d'erreur.
- [ ] CA3 : la règle « tutoiement » est ajoutée à `docs/design/principes.md`, section « Ton et rédaction », pour les prochains tickets.
- [ ] CA4 : aucun libellé tronqué à 360 dp, notifications toujours ≤ 40 caractères, tests mis à jour (textes attendus) ; quelques captures avant/après `docs/captures/041-*.png`.
- [ ] CA5 : la relecture des textes de santé et de sécurité par un professionnel qualifié (Q12) reste prévue ; le ticket change seulement la forme, pas le contenu.
