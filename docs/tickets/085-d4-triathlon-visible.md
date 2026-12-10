# Ticket 085-d4 — Triathlon visible

- **Statut** : À faire
- **Taille** : S
- **Dépendances** : 085-d1, 085-d2, 085-d3, **085-f** (sans l'export des segments, un triathlon restauré serait cassé : architecte § 8, risque 1), **123** (perte de poids attendue cumulée sur le triathlon : bloquant, décision du porteur du 10/12/2026), **124** (marge d'eau de 2 % partagée sur tout le triathlon, moteur v12 : bloquant, décision du porteur du 10/12/2026)
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 8)
- **Sources** : maquette `docs/design/085-triathlon.md` § 1.1 et « Décisions du porteur (10/12/2026) » n° 1 ; revue du PO § 3 et § 4.

## Objectif
Rendre le triathlon accessible : la tuile « Triathlon » est la seule porte d'entrée, ajoutée en dernier. Fusionné après 085-f ; pas d'installation sur le S25 entre d1 et d4 si un état intermédiaire montre des trous (note de PR, comme 084-h).

## Critères d'acceptation
- [ ] Choix « Triathlon » dans la création de séance (CA 2 de la fiche 085-d) : le groupe Sport garde ses 4 tuiles inchangées (libellés, tailles, ordre) et reçoit une tuile pleine largeur « Triathlon » (64 dp, icône triathlon, sous-titre « Natation, vélo, course ») ; choisir « Triathlon » désélectionne le sport simple et inversement.
- [ ] À 200 % sur 360 dp : sport en 3 rangées, options de format sur 2 rangées, compteur de transition sous le titre de la ligne ; aucun mot coupé.
- [ ] En modification, les tuiles de l'autre forme sont désactivées avec l'aide « Pour passer d'un triathlon à une séance simple, crée une nouvelle séance. » / « Pour faire un triathlon, crée une nouvelle séance. ».
- [ ] « Triathlon » n'est pas proposé comme sport principal du profil (premier lancement, Réglages › Profil) (CA 5 de la fiche 085-d).
- [ ] Test UI du parcours complet de la maquette : saisie → résultat → enregistrement → ravito → horaires → historique.
- [ ] Relecture finale des textes (tutoiement, aucun « Ironman » ni « 70.3 », aucun texte sur le froid ni l'accompagnateur).
- [ ] Parcours d'une séance simple inchangé (tests UI existants verts).
- [ ] Fiche Play Store : paragraphe « TRIATHLON » proposé par le PO (revue du 10/12, § 3), sans dose ni marque, sans rappel pendant avant le 085-e (ticket du chef de projet, à la livraison).

## Exigences du PO (revue des points du 085-d1, point 5 — `docs/revues/2026-12-10-085d1-po-points.md`)
Le choix d'un sport dans une saisie de triathlon **non enregistrée** la fait redevenir une séance simple (possible pour l'utilisateur à partir de ce ticket) :
- [ ] Revenir sur « Triathlon » dans la même saisie restitue ce qui avait été saisi (format, durées, distances, transitions, intensités) ; **à défaut**, dialogue de confirmation avant de quitter le triathlon si une de ses valeurs a été saisie ou modifiée (même règle que le changement de format).
- [ ] Aucun résultat de triathlon ne reste affiché ni enregistrable après le passage en séance simple (test).
