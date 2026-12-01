# Ticket 068 — Séance en cours J (2/2) : frise ondulée et cumuls « réalisé / cible »

- **Statut** : à faire
- **Taille** : S/M
- **Dépendances** : 067 (même fichier), 059
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`WavyTimeline`), §1.7 (onde fixe), §3.9 ; planche 1 écran 5 ; tickets 015, 037 ; ENF-8
- **Parallélisme** : en même temps que tous les autres tickets d'écran, sauf 067.

## Objectif
La frise de la séance devient une onde : onde citron = temps écoulé, piste plate = reste, perles = prises. Chaque ligne de cumul porte la forme de son nutriment et son état.

## Périmètre
- `feature/live/WavyTimeline.kt` (nouveau, dessin `Canvas`, ≈ 60 lignes) : hauteur 24 dp, trait 4,5 ; perles : faite (citron + coche), sautée (creuse grise + trait), en cours (ambre, 20 dp), à venir (anneau ambre). Position des perles calculée par une fonction pure testée (réutiliser `LiveSessionModel` si elle existe déjà).
- `LiveSessionScreen.kt` : lignes « réalisé / cible » avec `NutrientBadge` d'état (couleur + icône + mot) ; ligne « Eau — À la soif » (badge arche neutre, sans barre) gardée.
- Description d'accessibilité de la frise : « 3 prises faites sur 6, prochaine à 1:20 » (texte, pas de lecture détaillée).

## Critères d'acceptation
- [ ] CA1 : nombre de perles = nombre de prises du plan (test JVM et test Compose sur la description).
- [ ] CA2 : l'onde ne s'anime pas ; elle n'avance qu'avec le temps (aucune animation infinie).
- [ ] CA3 : chaque ligne de cumul porte forme + icône + mot (« OK », « En retard », « À la soif »).
- [ ] CA4 : pause : onde grisée ; prise sautée et prise faite distinguables sans la couleur (coche / trait).
- [ ] CA5 : consommation inchangée : pas de redessin plus d'une fois par seconde (mesure ou relecture documentée, ENF-8).

## Tests existants impactés
Tests de progression de la séance en cours (`LiveSessionScreenTest`, `LiveSessionModel` côté JVM) : inchangés ; la description de la frise s'ajoute.

## Captures et validation du porteur
Captures avant / après : début, milieu avec prises faites et sautées, pause → `docs/captures/068-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.
