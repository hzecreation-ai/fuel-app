# BUG-029 — L'onglet « Accueil » ne ramène pas à l'accueil depuis une séance ; pas d'avertissement de perte des modifications

- **Statut** : ouvert — signalé par le porteur en test sur S25 (28/11/2026)
- **Gravité** : majeure (navigation)
- **Lié à** : 010, 013, 014, 023 (routes `home/...`)

## Constat
Depuis une séance ouverte (résultat, composition, horaires, édition), appuyer sur l'onglet « Accueil » de la barre du bas ne fait rien : on reste sur l'écran.

## Attendu
- Appui sur « Accueil » ⇒ retour à la racine de l'onglet Accueil (vider la pile `home/...`).
- Si l'écran courant a des modifications non enregistrées (formulaire de séance/édition, composition, horaires, fiche produit), afficher d'abord un dialogue : « Quitter sans enregistrer ? Vos modifications seront perdues. » — **Continuer** (quitter) / **Annuler** (rester). Même règle pour les autres onglets.
- Test Compose : onglet Accueil depuis un sous-écran ⇒ accueil ; avec modifications ⇒ dialogue, Annuler garde l'écran, Continuer navigue.
