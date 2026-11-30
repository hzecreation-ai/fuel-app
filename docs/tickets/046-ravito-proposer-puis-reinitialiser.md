# Ticket 046 — Ravito : « Proposer un plan » devient « Réinitialiser » une fois le plan proposé

- **Statut** : à faire — demande du porteur (30/11/2026), à planifier
- **Taille** : S
- **Dépendances** : 013 (composition du ravito), BUG-030 (proposition de plan)

## Besoin (porteur)
Sur l'écran de composition du ravito, après un appui sur **« Proposer un plan »**, le bouton se transforme en **« Réinitialiser »**. Un appui sur « Réinitialiser » **efface la liste des produits sélectionnés** et le bouton redevient « Proposer un plan ».

## Critères d'acceptation
- [ ] CA1 : une fois le plan proposé, le bouton affiche « Réinitialiser » (icône + libellé, tutoiement si phrase, cible ≥ 48 dp).
- [ ] CA2 : « Réinitialiser » vide la liste des produits du plan et remet les jauges à zéro. Une confirmation ou un « Annuler » de 5 s évite d'effacer par erreur (à trancher avec le porteur ; proposition : « Annuler » de 5 s, comme sur la séance en cours).
- [ ] CA3 : une liste vide remet « Proposer un plan ». Si l'utilisateur modifie le plan proposé à la main, le bouton reste « Réinitialiser ».
- [ ] CA4 : le comportement d'« Enregistrer » est inchangé. Une séance déjà enregistrée n'est modifiée en base qu'à l'enregistrement.
- [ ] CA5 : tests (proposer puis réinitialiser, annuler, liste vidée à la main) ; captures `docs/captures/046-*.png`.
