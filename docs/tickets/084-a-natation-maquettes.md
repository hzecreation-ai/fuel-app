# Ticket 084-a — Natation : maquettes (designer-ux)

- **Statut** : à faire
- **Taille** : S
- **Agent** : designer-ux, validation par le porteur **avant** le code des tickets 084-e à 084-g et 084-j
- **Dépendances** : réponses du PO aux questions 8, 9, 11 et 14 de la fiche 084 (textes et parcours)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) (CA définitifs du PO du 07/12/2026, décisions de l'architecte du 08/12/2026)

## Objectif
Dessiner les écrans propres à la natation dans le design system J (`docs/design/`), sans code, pour que les tickets d'écran partent d'une forme validée par le porteur.

## Livrables (dans `docs/design/084-natation.md` et ses images)
1. **Saisie** (084-e) : choix « Natation » puis **piscine / eau libre** ; en eau libre seulement, « Ravitaillement prévu (accompagnateur, bateau, ponton) » ; réglage **facultatif** de la température de l'eau et de la combinaison, replié par défaut avec la mention de la valeur par défaut (18–24 °C, sans combinaison) (CA12) ; intensité au ressenti seul (CA15, selon la réponse à Q10) ; pas de bloc météo de l'air.
2. **Résultat « rien pendant »** (084-f) : piscine 60 min et eau libre sans ravitaillement : un bloc « Pendant : rien à prendre » avec la raison en clair, puis les conseils **avant** (repas ou collation riche en glucides 2–3 h avant, grand verre d'eau au moins 2 h avant, collation 30–60 g dans l'heure avant si la durée le demande) et **après** (bois selon ta soif ; repas habituel) (CA3, CA4, CA14) ; message « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur » (CA6).
3. **Résultat eau libre avec ravitaillement** (084-f) : cibles par heure, plafond retenu et son origine dans le détail du calcul, sudation estimée d'après l'eau.
4. **Carte accompagnateur** (084-g) : heure de chaque prise et quantité, lisible au bord ou sur un bateau (gros caractères, contraste AA en plein soleil), avec les mots « gel dans la combinaison » / « boisson tendue par l'accompagnateur ». Forme simple à montrer ou à transmettre (capture d'écran suffisante, pas d'impression).
5. **Séance en cours** sans rappel (084-g) : ce que montre l'écran quand aucune notification n'est programmée (CA16).
6. **Icône originale** « natation » (CA2), cohérente avec `ic_sport_cycling`, `ic_sport_running`, `ic_sport_trail` ; éventuellement une marque discrète piscine / eau libre pour l'historique. Pas de copie de Bike Fuel.

## Critères d'acceptation
- [ ] Les 6 livrables existent dans `docs/design/` et sont **validés par le porteur** (date et décision notées dans le document).
- [ ] Tous les textes tutoient ; aucun ne laisse entendre que la nutrition protège du froid, de l'hypothermie ou de la désorientation (CA10).
- [ ] Accessibilité minimale seulement : cibles ≥ 48 dp, contrastes AA, libellé de chaque icône et bouton.
- [ ] L'appli prescrit, elle ne contrôle pas : pas de case « pris » à cocher pour l'accompagnateur.

## Hors périmètre
Tout code. La page « méthode » (084-i, texte seulement, sans maquette).
