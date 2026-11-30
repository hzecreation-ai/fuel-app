# BUG-055 — Onglet « Accueil » sans effet après la duplication d'un produit (non reproduit)

- **Statut** : à analyser, **non reproduit** — signalé par le porteur sur le S25 (30/11/2026)
- **Gravité** : majeure si confirmé (navigation bloquée)
- **Lié à** : BUG-029 (changement d'onglet et dialogue « Quitter sans enregistrer ? »), 027 et 029 (éditeur de produit, « Dupliquer »), 038 (accueil)

## Constat (porteur)
Après avoir **créé un produit en dupliquant un autre** (« Dupliquer » dans l'éditeur de produit), un appui sur l'onglet **Accueil** de la barre du bas ne faisait rien. Le porteur n'a pas réussi à reproduire le problème ensuite.

## Vérifié le 30/11 sur le S25 (develop @ 669a8cb), sans reproduction
- Journal Android : aucun plantage ni exception de l'appli.
- Produits → Accueil ; Historique → Accueil ; ouvrir un produit, revenir à la liste, puis Accueil : tout fonctionne.
- Produit modifié sans enregistrer, puis Accueil : le dialogue « Quitter sans enregistrer ? » s'affiche, et « Continuer » ramène à l'accueil.
- Piège possible : quand on modifie un produit, le **clavier reste ouvert et masque la barre d'onglets**. Un appui à cet endroit tombe sur le clavier, pas sur « Accueil ».

## Pistes à vérifier (non testées sur l'appareil, pour ne pas créer de données)
1. « Dupliquer », puis **« Enregistrer » la copie**, puis « Accueil ».
2. « Dupliquer », puis **« Accueil » directement**, avec la copie non enregistrée : le dialogue doit s'afficher.
3. Le marqueur « modifications non enregistrées » (`unsaved`, clé = entrée de la pile) peut-il rester vrai après l'enregistrement de la copie, ou rester attaché à une entrée encore présente dans la pile ?

## À faire
Écrire un test Compose couvrant les chemins 1 et 2 de bout en bout (`MainScaffold`). S'il échoue, corriger. Sinon, fermer comme non reproduit, avec la remarque sur le clavier.
