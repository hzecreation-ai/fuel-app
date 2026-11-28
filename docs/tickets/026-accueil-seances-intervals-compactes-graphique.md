# Ticket 026 — Accueil : séances Intervals.icu en bandeau horizontal compact avec mini-graphique

- **Statut** : à faire — idée du porteur en test sur S25 (28/11/2026) ; **maquette du designer UX à valider avant le code**
- **Taille** : M
- **Dépendances** : 022 (section « Séances à venir »), 025 (pré-calcul), 018 (client Intervals)
- **Réf.** : ENF-10, ENF-12 (originalité)

## Constat
La section Intervals.icu de l'accueil prend beaucoup de place (une carte par séance en liste verticale).

## Besoin (porteur)
- Une **liste horizontale** qui n'affiche que **3 séances** sous forme de **vignettes compactes**, plus une **4ᵉ vignette « Tout voir »**.
- Chaque vignette montre seulement : l'**icône du type de séance** (vélo, course…), la **durée**, et un **mini-graphique des étapes** de la séance (blocs d'intensité dans le temps, comme le profil d'entraînement d'Intervals.icu — référence fournie par le porteur). **Pas de logo Intervals.icu dans la vignette** (décision du porteur, 28/11/2026) : la section entière est identifiée Intervals.icu par son titre/en-tête ; le logo reste réservé aux blocs des séances enregistrées (section « Séances prévues », 022 CA8).
- « Tout voir » ouvre une vue **planning de la semaine** (7 jours) avec toutes les séances Intervals.icu à venir, même présentation compacte, groupées par jour.
- En dessous reste la section « Séances prévues » (séances enregistrées dans l'appli).

## Critères d'acceptation
- [ ] CA1 : bandeau horizontal défilable de 3 vignettes max + vignette « Tout voir » (icône), hauteur réduite par rapport à la liste actuelle ; un appui sur une vignette garde le comportement du 022 (résultat calculé direct, 025 pour l'instantanéité).
- [ ] CA2 : mini-graphique dessiné à partir des étapes de la séance (`workout_doc` / étapes de l'événement Intervals.icu : durée, intensité % FTP ou zone, répétitions) — vérifier les champs exacts dans la doc OpenAPI officielle ; couleur par zone d'intensité (palette du design system), barres proportionnelles à la durée ; séance sans étapes ⇒ graphique neutre (barre unie) sans erreur.
- [ ] CA3 : « Tout voir » ⇒ écran « Semaine » : jours en en-tête (aujourd'hui → J+6), séances du jour en vignettes, jour sans séance indiqué ; même règles réseau/cache que le 022 (pas de requête supplémentaire non nécessaire).
- [ ] CA4 : accessibilité : chaque vignette lue d'un seul tenant (« Vélo, 1 h, endurance avec accélérations » ; l'origine Intervals.icu est annoncée une fois par l'en-tête de la section) ; le graphique a une description textuelle ; cibles ≥ 48 dp ; mode sombre.
- [ ] CA5 : style **original** (pas de copie visuelle d'Intervals.icu : formes, couleurs et mise en page propres à l'appli, ENF-12) ; maquette `docs/design/026-*.md/.svg` validée par le porteur avant code.
- [ ] Tests : conversion étapes → segments du graphique (répétitions, rampes, absence d'étapes), Compose (bandeau, « Tout voir », semaine).
