# Ticket 024 — Amélioration de l'interface (UI / design)

- **Statut** : à faire — demandé par le porteur (28/11/2026) ; **retours précis du porteur à compléter** avant de lancer
- **Taille** : M
- **Dépendances** : 009, 010, 012, 013, 014 (écrans existants) ; à coordonner avec 020 (finitions accessibilité/perf) et 022/023
- **Réf.** : ENF-10, ENF-11, ENF-12 (originalité, pas de ressemblance avec Bike Fuel)

## Objectif
Rendre l'appli plus agréable, lisible et cohérente, en particulier pendant l'effort et en extérieur.

## Retours du porteur (à compléter)
- [ ] _(à remplir : écrans ou détails qui ne plaisent pas, inspirations, couleurs souhaitées…)_

## Pistes déjà identifiées par l'équipe
- [ ] Identité visuelle : nom et icône définitifs (dépend de D4), palette de couleurs propre à l'appli (clair + sombre), typographie et espacements cohérents sur tous les écrans.
- [ ] Accueil plus « tableau de bord » : prochaine séance mise en avant, séances à venir (022), accès rapides (nouvelle séance, ravito, horaires).
- [ ] Résultat : chiffres clés plus visuels (glucides / eau / sodium en grandes tuiles avec icônes), avertissements hiérarchisés (sécurité en premier).
- [ ] Jauges du ravito (013) : couleurs « sous / dans / au-dessus de la cible » bien distinctes en mode sombre (constat QA 013), état aussi en texte/icône.
- [ ] Horaires (014) : frise chronologique visuelle de la séance (prises placées sur une ligne de temps), plutôt qu'une simple liste.
- [ ] Composants homogènes (cartes, boutons, champs numériques, messages d'erreur), animations sobres, états vides illustrés (pas de produits, pas de séance).
- [ ] Lisibilité en extérieur : contrastes WCAG AA vérifiés, tailles de texte, cibles ≥ 48 dp.
- [ ] Revue d'originalité avant publication (ENF-12).

## Préparation (01/12/2026)
Ticket reporté par le porteur. Pour qu'une refonte future reste fluide, voir l'**ADR 009** (`docs/decisions/009-interface-remplacable.md`, statut proposé) :
- règles R1 à R5 pour tous les nouveaux tickets : pas de couleur ni de taille de texte en dur dans `feature/`, composants maison pour ce qui se répète, écrans sans logique, ViewModels sans Android, tests indépendants du style ;
- préparation P1 (un seul thème de couleurs, effet visible, taille S), P2 (jetons typographie et dimensions, S), P3 (petit kit de composants maison, S à M), P4 (garde-fou automatique, optionnel, XS). Ces chantiers sont à transformer en tickets après validation du porteur.

## Critères d'acceptation
- [ ] Maquettes ou captures avant/après validées par le porteur avant implémentation.
- [ ] Mode clair et sombre conformes, contrastes AA, aucune régression des tests UI existants.
- [ ] Captures `docs/captures/024-*.png` des écrans modifiés.
