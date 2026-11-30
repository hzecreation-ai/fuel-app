# Ticket 047 — Carte de séance prévue : boutons « Ravito » et « Horaires » au même style, avec un état fait / en attente

- **Statut** : à faire — demande du porteur (30/11/2026) ; captures validées par le porteur avant le merge
- **Taille** : S
- **Dépendances** : 031 (cartes « Séances prévues »), 040 (▶ si plan et horaires), 043 (icônes du plan)

## Besoin (porteur)
Sur la carte d'une séance prévue, les deux boutons **« Modifier le ravito »** et **« Horaires des prises »** doivent avoir **le même style**.
- Le premier s'appelle simplement **« Ravito »**, le second **« Horaires »**.
- Chaque bouton affiche une icône d'état :
  - **coche verte** quand l'étape est faite (plan de ravito défini ; horaires enregistrés) ;
  - **sablier orange** quand elle est en attente.

## Critères d'acceptation
- [ ] CA1 : deux boutons de même style et de même taille, côte à côte, libellés « Ravito » et « Horaires », cible ≥ 48 dp.
- [ ] CA2 : état « fait » = coche verte (vert de la palette, « dans la cible ») ; état « en attente » = sablier orange (ambre « ravito » de la palette, ou une teinte orange dédiée si l'ambre gêne). Contrastes AA. Le libellé lu à voix haute dit l'état (« Ravito : fait », « Horaires : en attente ») : la couleur n'est jamais seule.
- [ ] CA3 : « Ravito » est fait quand le plan contient au moins un produit. « Horaires » est fait quand les horaires sont enregistrés et à jour, avec la même règle que le ▶ du 040 (`hasSavedSchedule`, pas « à recalculer »).
- [ ] CA4 : sans plan, les deux boutons s'affichent quand même, à la place du bouton ambre « Composer le ravito » du 031 : « Ravito » ouvre la composition, « Horaires » est désactivé tant qu'il n'y a pas de plan. Ce choix est à confirmer par le porteur sur les captures.
- [ ] CA5 : le ▶ du 040, les icônes du plan (031/043) et la ligne « Modifier la séance / Supprimer » ne changent pas.
- [ ] CA6 : tests (états fait / en attente, plan vide, horaires à recalculer) ; captures `docs/captures/047-*.png` (carte sans plan, avec plan sans horaires, complète ; clair et sombre).
