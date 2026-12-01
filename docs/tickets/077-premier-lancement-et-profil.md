# Ticket 077 — Premier lancement et profil (J)

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 058, 059, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.1 ; tickets 009, 041 ; INF-1, PRO-1
- **Parallélisme** : en même temps que 078 et 079 (ce ticket possède `feature/onboarding/*` et `feature/profile/ProfileFormFields.kt` ; l'écran « Profil » des réglages, dans `SettingsScreens.kt`, appartient à 078 mais réutilise ces champs) et que les autres écrans.

## Objectif
Le premier lancement de J : une étape par écran, titre en phrase, une grande forme tonale par étape en illustration, progression « 2 sur 4 » en texte. Les champs du profil, partagés avec les réglages, prennent le style de J.

## Périmètre
- `OnboardingScreen.kt`, `HealthDisclaimer.kt` : avertissement santé (texte complet dans un bloc, case à cocher obligatoire), sport principal en `ChoiceGroup` de grandes tuiles, profil (FTP, poids, transpiration, tous facultatifs), notifications, guide rappels et batterie ; une forme de nutriment tonale (gemme, fleur, arche) par étape ; « Continuer » en `FloatingBottomAction`.
- `ProfileFormFields.kt` : `FuelNumberField` et `ChoiceGroup` (utilisés aussi par le profil des réglages).
- Premier lancement : c'est aussi l'occasion de dire le code des formes (« fleur = glucides, arche = eau, gemme = sodium ») dans une phrase, sans écran de plus (proposition du designer, risques de J).

## Critères d'acceptation
- [ ] CA1 : fond et action respectent le thème (citron en sombre, encre en clair).
- [ ] CA2 : « Continuer » n'est jamais masqué par le clavier ; désactivé tant que l'avertissement n'est pas accepté.
- [ ] CA3 : à 200 %, le texte de l'avertissement défile sans coupe.
- [ ] CA4 : le texte santé est identique à l'actuel, au tutoiement.
- [ ] CA5 : erreur de saisie sous le champ (contour + icône + phrase) ; valeurs facultatives toujours facultatives.

## Tests existants impactés
`OnboardingFlowTest`, `OnboardingScreenTest`, `OnboardingQaTest`, `ProfileFormTest`, `ProfileFormQaTest`, `ProfileScreenTest` : textes conservés. `OnboardingFlowTest` attend l'accueil par `home_title` : remplacé par l'étiquette du titre de l'accueil (fait au 063).

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : chaque étape, avertissement non accepté, erreur de saisie → `docs/captures/077-*.png`. Installation sur le S25 (après effacement des données de l'appli, avec l'accord du porteur) ; accord du porteur noté ici avant le merge.
