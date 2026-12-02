# Ticket 083 — Catalogue des sports (préalable à tout nouveau sport)

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : M (2 à 3 jours)
- **Priorité** : 2 (après les correctifs rapides 086 à 089)
- **Dépendances** : 086 (profil de sudation unique), idéalement 087

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 et recommandation 1.
Le sport est une énumération `Sport { CYCLING, RUNNING, TRAIL }` rangée dans `:data` (l'architecture la plaçait dans le moteur), doublée d'`EnduranceSport` dans `:engine`. Les règles propres à chaque sport sont implicites : 26 tests `== Sport.X` dans 10 fichiers, dont une dizaine que le compilateur ne vérifie pas (un nouveau sport tomberait en silence dans la branche « par défaut » : « flasque » affiché pour un nageur, pas de mode puissance, absent de l'onboarding…). L'icône du sport est écrite en 3 copies.

## Objectif
Un seul endroit décrit ce que chaque sport permet. Aucun changement visible pour l'utilisateur.

## Critères d'acceptation
- [ ] CA1 : `Sport` est déplacé dans `:engine` (ou un package de modèle du domaine) avec des caractéristiques déclaratives, au minimum : `supportsPower`, `supportsCourseEstimate` (distance + D+), `container` (bidon / flasque), `canFuelDuringEffort`.
- [ ] CA2 : plus aucun test `== Sport.X` hors du catalogue ; chaque règle passe par une caractéristique ou un `when` exhaustif.
- [ ] CA3 : un seul `SportUi.kt` porte libellé, icône, verbe du titre de l'accueil et nom du contenant ; les 3 copies d'`iconRes` et les 2 correspondances de libellés disparaissent ; la liste `SPORTS` de l'onboarding/profil vient de `Sport.entries`.
- [ ] CA4 : `EnduranceSport` disparaît du moteur ou se réduit au choix de méthode ; la correspondance manuelle de `SessionCalculator.kt:233` disparaît.
- [ ] CA5 : la table des types Intervals.icu → `Sport` est déclarée à un seul endroit.
- [ ] CA6 : `:network` ne dépend plus de `:data` (identifiants Intervals.icu passés en paramètre).
- [ ] CA7 : aucune migration Room ni changement du format d'export (le sport reste stocké par son nom) ; tous les tests existants passent sans changement de comportement.
- [ ] CA8 : un test garde-fou échoue si un fichier hors du catalogue compare un `Sport` à une constante.

## Notes
- Mettre à jour `docs/architecture.md` (§4, emplacement du sport) ; ADR si l'architecte le juge utile.
- Ne pas ajouter de sport dans ce ticket (voir 084 et 085).
