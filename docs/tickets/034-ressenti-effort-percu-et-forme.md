# Ticket 034 — Ressenti de fin de séance : effort perçu et forme, avec émoticônes

- **Statut** : à faire — demande du porteur (30/11/2026) ; captures validées par le porteur avant merge
- **Taille** : M
- **Dépendances** : 016 (formulaire de ressenti, historique)
- **Réf.** : HIS-2, docs/design/principes.md

## Besoin (porteur)
Revoir le formulaire de ressenti de fin de séance (016) sur le modèle de ce que proposent les montres de sport en fin d'activité (Garmin cité en exemple). Le porteur veut deux questions principales :
1. **Intensité ressentie de la séance** : de « très facile » à « très difficile ».
2. **Forme à la fin de la séance** : par exemple de « très faible » à « très fort », en passant par « normal ».

Chaque niveau est illustré par une **émoticône**.

L'inspiration est fonctionnelle seulement. Les libellés, les émoticônes et le style sont **propres à l'appli** : aucun texte, pictogramme ni visuel repris de Garmin (règle « ne pas copier » de CLAUDE.md, ENF-12).

## Critères d'acceptation
- [ ] CA1 : question « Comment as-tu trouvé la séance ? », échelle d'effort perçu de très facile à très difficile. Le nombre de niveaux (5, ou 10 avec regroupements) est à choisir par le PO, avec justification (échelle d'effort perçu reconnue en endurance).
- [ ] CA2 : question « Comment te sens-tu à la fin ? », 5 niveaux de très faible à très fort, « normal » au milieu.
- [ ] CA3 : une émoticône originale par niveau (vectorielle, palette validée, lisible en clair et en sombre), plus un libellé texte. La couleur ne porte jamais seule l'information.
- [ ] CA4 : le confort digestif reste disponible : c'est la donnée clé d'une appli de nutrition. Il peut devenir une 3ᵉ question compacte ou rester parmi les symptômes ; le PO tranche. Symptômes et note libre restent facultatifs.
- [ ] CA5 : remplissable en 2 à 3 appuis, en moins de 30 s, sans clavier. « Plus tard » est conservé.
- [ ] CA6 : persistance avec une migration Room automatique (schéma exporté, test). Les ressentis déjà saisis (énergie 1–5, confort 1–5) restent lisibles et affichés dans l'historique, avec une correspondance documentée (par exemple énergie → forme).
- [ ] CA7 : la fiche de séance de l'historique (016) et l'export/import (017) suivent le nouveau modèle.
- [ ] CA8 : cibles ≥ 48 dp, accessibilité minimale (libellés). Captures `docs/captures/034-*.png` en clair et en sombre, validées par le porteur.
