# Design 022 — Accueil « Séances à venir » (Intervals.icu)

> designer-ux, 28/11/2026 — **à valider par le porteur avant implémentation**. Palette et règles : `principes.md`. Maquette : `022-accueil.svg`.

## Problème constaté
L'accueil actuel ne met rien en avant : pour calculer une séance déjà planifiée dans Intervals.icu, il faut passer par Réglages / liste 018 puis le formulaire. Le résultat (capture 010) est une suite de cartes grises identiques, sans hiérarchie.

## Proposition
Accueil = tableau de bord court : (1) séance en cours ou prochaine prise si une séance tourne, (2) **Séances à venir (Intervals.icu)**, (3) accès rapides (*retirés par le ticket 038 : seul reste le bouton « Nouvelle séance » en fin d'accueil*). Un appui sur une séance → **Résultat calculé directement** (CA3).

## Parcours

```
Accueil ──appui ligne──▶ [données complètes ?]
   │                          ├─ oui ─▶ Résultat (calculé, bandeau « Depuis Intervals.icu »)
   │                          │            ├─ Modifier les paramètres ─▶ Nouvelle séance pré-remplie
   │                          │            └─ Enregistrer ─▶ snackbar « Séance enregistrée » + bouton « Composer le ravito » ─▶ 013
   │                          └─ non ─▶ Nouvelle séance pré-remplie, champs « À compléter » ─▶ Calculer ─▶ Résultat
   ├─ ligne « Enregistrée » ─▶ Détail de la séance existante (pas de doublon)
   ├─ ligne « Terminée » (ticket 045) ─▶ Fiche de la séance (comme depuis l'historique)
   ├─ sans clé ─▶ ligne « Connecter Intervals.icu » ─▶ Réglages › Intervals.icu
   └─ hors ligne / erreur ─▶ bandeau non bloquant + cache de session
```

## Écran 1 — Accueil

Barre du haut : titre « Accueil » (nom de l'appli quand D4 tranché), icône Actualiser (48 dp, `contentDescription` « Actualiser les séances »). Tirer pour rafraîchir aussi actif.

**Section A — Séance en cours** (seulement si une séance est `RUNNING`/`PAUSED`) : carte tertiary pleine largeur « Séance en cours · 1:12 — Prochaine prise dans 6 min » → ouvre l'écran 015. Priorité absolue, en tête.

**Section B — Séances à venir (Intervals.icu)**
- En-tête : « Séances à venir » + sous-titre 14 sp « Intervals.icu · 7 prochains jours ».
- Groupement par jour : intercalaire « Aujourd'hui », « Demain », puis « Lundi 1 déc. ».
- **Carte séance** (hauteur ≥ 72 dp, cliquable entière) :
  - ligne 1 (16 sp Medium) : nom Intervals, 1 ligne max (ellipse autorisée sur le nom seulement) ;
  - ligne 2 (14 sp, onSurfaceVariant) : `icône sport · 9:30 · 2 h 30 · IF 0,72` (ou « Niveau modéré » si pas d'IF) ;
  - à droite : chevron `›` ; pour une course : pastille « Course A » (B, C) ;
  - si déjà enregistrée : pastille primary « Enregistrée » (icône coche ; ex-« Déjà enregistrée », ticket 045) à la place du chevron ;
  - si la séance enregistrée est terminée (ticket 045) : pastille « Terminée » en indigo (`FuelPalette.done`), l'appui ouvre sa fiche ;
  - si donnée manquante détectée : pastille « À compléter » (icône crayon, couleur « sous la cible »).
  - **Aucun chiffre de glucides / eau / sodium** (CA2).
  - TalkBack, lu d'un tenant : « Demain 9 h 30, Sortie longue Z2, vélo, 2 heures 30, IF 0,72. Appuyer pour calculer. »
- Maximum 5 cartes visibles, puis « Voir les 3 autres » (bascule).

**États de la section B**

| État | Affichage (texte exact) |
|---|---|
| Chargement initial | 3 cartes squelettes grisées (pas de spinner plein écran), libellé TalkBack « Chargement des séances » |
| Liste vide | « Aucune séance planifiée ces 7 prochains jours. » + lien « Nouvelle séance » |
| Sans clé | ligne discrète : icône lien + « Connecter Intervals.icu » + « pour voir vos séances planifiées » → Réglages |
| Hors ligne | bandeau 14 sp (icône nuage barré) : « Hors ligne — séances affichées : dernière mise à jour 9:12. » (ou « Hors ligne — impossible de charger les séances. » sans cache) + « Réessayer » |
| Erreur 401 | « Clé Intervals.icu refusée. » + « Vérifier la clé » → Réglages |
| Autre erreur | « Intervals.icu ne répond pas. » + « Réessayer » |
| Rafraîchissement | indicateur pull-to-refresh M3 seulement ; la liste reste affichée |

> **Retiré par le ticket 038 (30/11/2026)** : plus de section « Accès rapides ». L'accueil se termine par « Nouvelle séance » (bouton plein vert sapin 56 dp, pleine largeur) ; le « + » du ticket 033 est masqué tant que ce bouton est visible. Texte d'origine conservé ci-dessous pour l'historique.

**Section C — Accès rapides** : 3 boutons tonals ≥ 48 dp sur une ligne (2 lignes si police agrandie) : « Nouvelle séance », « Mes produits », « Historique ».

## Écran 2 — Résultat (ouvert depuis une séance Intervals)
Même écran que le 010, avec :
- **Bandeau source** en tête (surface variante, 14 sp) : « Depuis Intervals.icu · Sortie longue Z2 · Demain 9:30 ».
- **Bandeau météo** si position non autorisée : icône info + « Météo inconnue : calcul pour 20 °C et 50 % d'humidité. » + « Utiliser ma position ». Si météo auto : « Météo prévue : 14 °C, 70 % (Lyon). »
- Trois **tuiles** glucides / eau / sodium (proposition 024 : icône + chiffre 36 sp + total), avertissements de sécurité **avant** les tuiles s'il y en a (couleur error + icône).
- Barre d'actions basse fixe : bouton plein « Enregistrer » + bouton texte « Modifier les paramètres ».
- Après Enregistrer : le bouton devient « Composer le ravito » (plein, tertiary) ; snackbar « Séance enregistrée ». Second retour arrière → Accueil, la carte affiche « Enregistrée ».
- Calcul en cours (< 1 s attendu) : indicateur linéaire sous la barre du haut, tuiles en squelette.

## Écran 3 — Nouvelle séance pré-remplie (cas « donnée manquante », CA3c)
- Bandeau en tête : « Il manque des informations pour calculer cette séance. »
- Champs manquants : contour error + texte d'aide « À compléter » ; focus automatique sur le premier ; défilement jusqu'à lui.
- Cas FTP absente : aide « FTP nécessaire pour l'IF Intervals — ou choisissez un niveau d'intensité. »
- Cas sport non pris en charge : « Sport non pris en charge (natation). Choisissez vélo, course ou trail. »

## Critères d'acceptation UI (testables)
- [ ] UI-1 : aucune carte de la section ne contient « g », « mL » ou « mg » (test Compose sur les textes).
- [ ] UI-2 : chaque carte est un seul nœud cliquable ≥ 72 dp de haut, `contentDescription` fusionné au format ci-dessus.
- [ ] UI-3 : appui sur une séance complète → écran Résultat affiché sans passer par le formulaire (test de navigation) ; bandeau « Depuis Intervals.icu » présent.
- [ ] UI-4 : appui sur une séance incomplète → formulaire avec le bandeau et au moins un champ en état « À compléter », focus dessus.
- [ ] UI-5 : séance déjà enregistrée → pastille « Enregistrée » et navigation vers le détail existant (aucune nouvelle ligne en base).
- [ ] UI-6 : chaque état du tableau (chargement, vide, sans clé, hors ligne avec/sans cache, 401, erreur) a son test Compose avec le texte exact ; le reste de l'accueil reste cliquable dans tous ces états.
- [ ] UI-7 : après « Enregistrer », le bouton principal devient « Composer le ravito » et ouvre le 013 sur cette séance.
- [ ] UI-8 : clair et sombre conformes à `principes.md` ; aucun texte tronqué à 200 % de taille de police (nom exclu).
- [ ] UI-9 : capture `docs/captures/022-accueil-*.png` (clair, sombre, hors ligne) et `022-resultat-intervals.png`.

## Ajout du porteur (28/11/2026) — distinguer l'origine des séances

- Sur l'accueil, **chaque bloc de séance indique son origine** :
  - séance venant d'**Intervals.icu** (planifiée ou enregistrée avec `origin = INTERVALS`) : **icône Intervals.icu** dans le bloc (en haut à droite, 20–24 dp), avec description TalkBack « Séance Intervals.icu » ;
  - séance **créée à la main** (`origin = MANUAL`) : pas d'icône Intervals ; icône neutre « crayon/main » discrète ou aucune icône (à trancher à la maquette), TalkBack « Séance créée à la main ».
- Le même marqueur apparaît partout où une séance est listée (accueil, futur historique 016).
- **Logo** : vérifier les conditions d'utilisation de la marque Intervals.icu avant d'embarquer son logo officiel ; à défaut, utiliser un pictogramme original (ex. icône « calendrier synchronisé ») accompagné du texte « Intervals.icu ». Ne pas dessiner une imitation du logo.
- Critère UI-10 : une séance Intervals et une séance manuelle sont distinguables d'un coup d'œil et à la lecture TalkBack.
