# Ticket 017 — Export / import et suppression totale des données

- **Statut** : à faire
- **Taille** : S
- **Dépendances** : 016
- **Réf.** : ADR 002, architecture §5.4 ; ENF-4, ENF-5, R10

## User stories couvertes
HIS-5 (CA1, CA2) ; ENF-4 (suppression en un geste).

## Critères d'acceptation
- [ ] HIS-5 CA1 : export d'un fichier JSON unique, versionné, lisible (profil, produits, modèles, historique) via le sélecteur de fichiers système.
- [ ] HIS-5 CA2 : import sur un autre appareil/émulateur restituant les mêmes données (test aller-retour = identité).
- [ ] Le fichier ne contient aucun secret (clé Intervals.icu exclue — test).
- [ ] Fichier invalide ou de version future ⇒ message clair, aucune donnée modifiée.
- [ ] ENF-4 : « Supprimer toutes mes données » (double confirmation) vide base, profil et coffre (clé Intervals.icu), annule les alarmes.
