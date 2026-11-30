# Ticket 037 — Séance en cours : carte de la prise notifiée et compte à rebours négatif

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : S
- **Dépendances** : 015 (écran Séance en cours)
- **Réf.** : docs/design/015-seance-en-cours.md, docs/design/principes.md (règles pour l'effort)

## Besoin (porteur)
Sur l'écran « Séance en cours », la carte du haut montre la prochaine prise (« Prochaine prise dans … »). Dès qu'une prise est notifiée, **la carte doit changer d'état** et le rester tant que l'athlète n'a pas appuyé sur « Pris » ou « Sauté ».

Dans cet état, au lieu d'afficher « MAINTENANT » (`live_now`), la carte affiche un **compte à rebours négatif**, c'est-à-dire le temps écoulé depuis la notification : « −0:45 », « −2:10 »…

## Critères d'acceptation
- [ ] CA1 : quand une prise passe à l'état notifié (`FIRED`), la carte bascule dans un état « prise à prendre » visuellement distinct de l'attente : par exemple fond ou bordure ambre « ravito » (principes.md), titre « À prendre » et icône du produit. Elle montre le produit et la quantité, avec les boutons Pris et Sauté mis en avant.
- [ ] CA2 : le chiffre géant affiche le temps écoulé depuis l'heure prévue de la prise, en négatif (« −m:ss », puis « −h:mm:ss » au-delà d'une heure), mis à jour chaque seconde. Les pauses sont décomptées : l'écart est figé pendant une pause.
- [ ] CA3 : la carte revient à « Prochaine prise dans … » dès que la prise est marquée Pris ou Sauté, depuis l'écran ou depuis la notification (montre comprise). Avec « Annuler » (5 s), elle revient à l'état « à prendre ».
- [ ] CA4 : si plusieurs prises sont en attente (aucune réponse donnée), la carte montre la plus ancienne et indique « +N en attente ». Les prises passées `MISSED` (règle des 5 min, 15 min en mode dégradé) ne restent pas en attente.
- [ ] CA5 : lisible en moins de 2 s, sur fond noir. La couleur n'est jamais le seul signal : le texte « À prendre » et le signe « − » sont toujours présents.
- [ ] CA6 : tests (bascule des états, compte négatif, pause, annuler, plusieurs prises en attente) ; captures `docs/captures/037-*.png`.

## Question pour le PO
Faut-il, au-delà d'un certain retard (par exemple 15 min), proposer « Sauté » par défaut ou un message « ne pas rattraper » ? Ce serait cohérent avec la règle des prises manquées du 015.
