# Ticket 085-d — Triathlon : saisie multi-segments, résultat et Horaires à segments

- **Statut** : Découpé (10/12/2026) en 085-d1, 085-d2, 085-d3, 085-d4 : fiche parent, voir « Découpage » en fin de fiche
- **Taille** : L (d1 L−, d2 M, d3 M, d4 S)
- **Dépendances** : 085-b, 085-c ; maquette `designer-ux` validée par le porteur avant le code
- **Parent** : 085 (ADR 014 § 3 et § 4)

## Objectif
Saisir un triathlon à la main, afficher son plan par segment et au total, et ses horaires dans l'écran Horaires commun.

## Critères d'acceptation
- [ ] Maquette du formulaire, du résultat et de l'écran Horaires à segments validée par le porteur (`docs/design/`).
- [ ] Choix « Triathlon » dans la création de séance ; segments en ordre fixe natation, T1, vélo, T2, course (non réordonnables).
- [ ] Format prérempli **S, M, L, XXL** (distances et durées types de la fiche 085-a, intensités du PO du 10/12/2026) ou **Libre** ; toute valeur préremplie reste modifiable. « Ironman » et « 70.3 » (marques déposées) ne s'affichent nulle part (décisions du porteur du 10/12/2026 n° 2 et n° 5, qui remplacent « Sprint, M, 70.3, Ironman » du 09/12).
- [ ] Par segment sportif : durée, distance / dénivelé si pertinent, intensité selon le sport (puissance ou effort perçu au vélo) ; natation : durée, distance et intensité seulement (eau libre imposée : **ni** lieu, **ni** température de l'eau, **ni** combinaison, **ni** ravitaillement) ; transitions : durée seule, préremplie.
- [ ] « Triathlon » n'est pas proposé comme sport principal du profil (porteur, 09/12/2026).
- [ ] Conditions communes saisies une fois (météo, poids, sudation, intestin entraîné).
- [ ] Résultat : cibles par segment et total ; aucune prise en natation, T1 ni T2 ; rattrapage de la natation visible sur le vélo ; avertissement si plus de 10 g n'ont pas pu être rattrapés ; conseils avant / après de la séance ; pas de message ni de carte accompagnateur.
- [ ] Ravitaillement proposé par segment avec son contenant (`session_item.segmentPosition`).
- [ ] Écran Horaires : une section par segment avec sa règle (« rien pendant » ou « toutes les N min ») et ses bornes, lues dans les propriétés du sport du segment et dans les réglages d'échéancier du segment rendus par le moteur (vélo : premiers glucides à 15 min, rien de bloqué en fin de vélo ; course : 10 / 15), jamais dans `scheduleFor(session.sport)` ni dans le nom du sport.
- [ ] Séance enregistrée en `MULTISPORT` avec ses segments ; rouverte depuis l'historique, elle restitue la même saisie et le même résultat.
- [ ] Cibles tactiles ≥ 48 dp, libellés sur icônes et boutons, contrastes AA.
- [ ] Le parcours d'une séance simple est inchangé (tests UI existants verts).

## Découpage (architecte, 10/12/2026)
Fiche parent : le travail se fait dans les sous-tickets ci-dessous (`docs/revues/2026-12-10-085d-architecte.md` § 8). La maquette est validée par le porteur (« Décisions du porteur (10/12/2026) » de `docs/design/085-triathlon.md`) ; les revues du PO (`docs/revues/2026-12-10-085d-po.md`) et de l'architecte du 10/12/2026 **priment** sur elle en cas d'écart.

| Sous-ticket | Contenu | CA de cette fiche | Dépend de |
|---|---|---|---|
| [085-d1](085-d1-triathlon-saisie-resultat-enregistrement.md) | Saisie, erreurs situées, résultat et détail, enregistrement `MULTISPORT`, réouverture, modification, icône et ligne d'historique, « Démarrer » masqué ; aucune tuile | 2 (ordre fixe), 3, 4, 6, 7, 10, 11, 12 | 085-c |
| [085-d2](085-d2-triathlon-ravito-par-segment.md) | Ravito par segment (sélecteur Vélo / Course) | 8, 11, 12 | d1 |
| [085-d3](085-d3-triathlon-horaires-a-segments.md) | Horaires à segments, migration 10 → 11 | 9, 11, 12 | d2 |
| [085-f](085-f-triathlon-export-et-historique.md) (élargi) | Export / import des segments, filtre « Triathlon » de l'historique | — | d3 |
| [085-d4](085-d4-triathlon-visible.md) | Tuile « Triathlon », profil sans triathlon, parcours complet | 2 (tuile), 5, 11, 12 | d1, d2, d3, 085-f |

CA 1 (maquette validée par le porteur) : fait le 10/12/2026. Visibilité : la tuile « Triathlon » est la seule porte d'entrée, ajoutée par le 085-d4 ; avant, les écrans ne sont atteignables que par les tests (même méthode que la natation, masquage D6).
