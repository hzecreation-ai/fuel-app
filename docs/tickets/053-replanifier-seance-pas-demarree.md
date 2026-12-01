# Ticket 053 — Proposer de replanifier une séance « Pas démarrée »

- **Statut** : en cours (01/12/2026) — retenu par le porteur, décisions ci-dessous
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

## Décisions du porteur (01/12/2026)
- **Retenu** : le porteur veut la fonctionnalité.
- **Déplacer, pas dupliquer** : la même séance (même id) change de départ et redevient une séance prévue à venir, avec son plan de ravito et ses horaires. Elle quitte donc l'historique des séances manquées.
- **Intervals.icu : appli seulement.** Rien n'est écrit sur le compte du porteur (l'écriture relève du 048, en V2). La séance garde son origine et son id externe.
- **Choix du jour : Aujourd'hui, Demain, ou une date libre** choisie dans un calendrier (sélecteur de date Material 3).

## Critères d'acceptation (précisés par le chef de projet, 01/12/2026)
- [ ] CA1 : sur la fiche d'une séance « Pas démarrée » dans l'historique, un bouton « Replanifier » (≥ 48 dp, libellé d'accessibilité) s'affiche à côté de « Enregistrer comme faite ».
- [ ] CA2 : « Replanifier » ouvre le choix du nouveau départ : jour (Aujourd'hui, Demain, date libre au calendrier) et heure. Seul un départ **futur** est accepté : les jours passés sont grisés dans le calendrier, et une heure déjà passée aujourd'hui est refusée avec un message clair.
- [ ] CA3 : après validation, la **même séance** (même id, pas de doublon) a le nouveau départ et réapparaît sur l'accueil parmi les séances prévues. Plan de ravito conservé ; prises gardées avec leurs décalages relatifs, heures réelles recalculées sur le nouveau départ (même règle que « départ seul » du 023, CA3).
- [ ] CA4 : météo. Si la température et l'humidité venaient de la prévision automatique (`AUTO`, BUG-033), elles sont récupérées de nouveau pour le nouveau départ. Si la prévision n'est pas disponible (hors ligne ou trop loin dans le temps), on garde les valeurs précédentes, avec le même comportement qu'aujourd'hui en saisie. Des valeurs saisies à la main restent inchangées. Si la météo change les besoins, les jauges sont à jour et la règle du 023 (CA3, « horaires à recalculer ») s'applique.
- [ ] CA5 : séance Intervals.icu : origine et id externe conservés, aucun appel d'écriture à Intervals.icu. Une synchronisation suivante ne remet pas l'ancienne date et ne recrée pas la séance en double (à vérifier dans l'import du 022).
- [ ] CA6 : la séance replanifiée ne s'affiche plus comme « Pas démarrée » dans l'historique. Si elle est à nouveau manquée, elle y revient (statut calculé comme aujourd'hui).
- [ ] CA7 : textes au tutoiement dans les ressources ; état conservé à la rotation et à la mort du processus ; tests du dépôt, du ViewModel et Compose (séance manuelle, séance Intervals.icu, date passée refusée, météo `AUTO` contre saisie manuelle).

## Hors périmètre
Notification de séance manquée ; déplacer l'événement sur Intervals.icu (048) ; dupliquer une séance.
