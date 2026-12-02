# BUG-130 — Frise de la séance illisible sur une longue séance : perles qui se chevauchent, onde et états cachés

- **Statut** : ouvert — pour décision (PO / designer), constaté en revue + QA du ticket 068 (PR #87), 02/12/2026
- **Gravité** : moyenne (pas de donnée fausse, la phrase de description et la liste « Prises » restent justes ; mais la frise ne remplit plus son rôle sur les sorties longues, cœur de cible des sportifs d'endurance)
- **Lié à** : ticket 068 (hypothèse du développeur « les perles peuvent se chevaucher »), CA4 du 068, `024-j-specs.md` §2 `WavyTimeline`

## Étapes
1. Ultra de 16 h, une prise toutes les 15 min (64 prises), une sur quatre sautée, 30 répondues.
2. Ouvrir la séance en cours sur 360 dp (capture `068-qa-ultra-16h-100.png`, produite par `WavyTimelineQaTest` avec `FUEL_CAPTURES_DIR`).

## Attendu
On lit d'un coup d'œil le temps écoulé (onde), les prises faites (coche) et sautées (trait), sans la couleur (CA4).

## Obtenu
≈ 340 dp pour 64 perles de 16 dp : ≈ 5 dp entre deux centres. Les perles forment un ruban continu : l'onde citron est entièrement cachée, coches et traits ne se lisent plus (faite et sautée ne se distinguent plus sans la couleur), les 34 anneaux à venir font une chenille ambre. Le chevauchement commence dès ≈ 21 prises (16 dp × 21 ≈ 340 dp), soit par exemple 5 h 15 avec une prise toutes les 15 min, ou 7 h toutes les 20 min.

## Pistes (à trancher)
- Taille des perles adaptée à l'écart (diamètre = min(16 dp, écart − 2 dp), au moins 4 dp) ; sous un seuil, perles en simples points sans coche ni trait, l'état restant porté par la couleur et la liste « Prises ».
- Ou n'afficher en perles que la fenêtre autour de l'heure courante (± 1 h), le reste en piste.
- Ou une perle par heure avec le nombre de prises faites.
