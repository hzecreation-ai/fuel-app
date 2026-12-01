# Ticket 053 — Proposer de replanifier une séance « Pas démarrée »

- **Statut** : à faire — note du porteur (01/12/2026), à planifier
- **Taille** : S/M
- **Dépendances** : 016 (historique, badge « Pas démarrée », « Enregistrer comme faite »), 023 (modifier une séance), 040 (▶), BUG-033 (météo au départ), 014 (horaires)

## Besoin (porteur)
Quand une séance passe au statut **« Pas démarrée »** (fin prévue dépassée sans démarrage), l'appli **propose de la replanifier**.

## Pistes à préciser lors de la planification
- **Où** : sur la fiche de la séance dans l'historique, à côté de « Enregistrer comme faite » (016) ; éventuellement sur l'accueil le jour même, ou par une notification le lendemain (à trancher : pas de notification sans accord).
- **Comment** : « Replanifier » ouvre le choix d'un nouveau jour et d'une nouvelle heure (aujourd'hui, demain, date libre). La séance repasse en « prévue » avec son plan de ravito ; les horaires des prises sont recalculés sur le nouveau départ, et la météo est récupérée de nouveau (BUG-033).
- **Séance Intervals.icu** : la date vient d'Intervals.icu. Faut-il seulement replanifier dans l'appli, ou aussi déplacer l'événement dans Intervals.icu ? Cette seconde option serait une écriture sur le compte du porteur, à rapprocher du ticket 048.
- **Variante** : « Dupliquer pour une autre date » au lieu de déplacer, pour garder la trace de la séance manquée.

## Critères d'acceptation (à préciser)
- [ ] Action « Replanifier » visible sur une séance « Pas démarrée ».
- [ ] Nouveau départ choisi ⇒ séance « prévue », plan conservé, horaires et météo recalculés.
- [ ] Comportement défini pour une séance Intervals.icu.

## Note du porteur (01/12/2026) : repenser l'utilité de cette fonctionnalité
Avant de planifier ce ticket, se demander **si l'appli doit vraiment proposer cette fonctionnalité**. Il existe déjà un moyen de replanifier : **supprimer la séance de l'historique, puis la recréer**, depuis « Nouvelle séance » ou depuis Intervals.icu. Les questions ouvertes ci-dessus restent valables si le ticket est retenu.
