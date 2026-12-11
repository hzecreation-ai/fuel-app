# BUG-221 — Triathlon en cours : une prise du vélo restée sans réponse reste « À prendre » pendant toute la course

- **Statut** : Ouvert (trouvé le 11/12/2026 en revue + QA de BUG-217 à BUG-220, point de recette du PO sur BUG-219)
- **Gravité** : mineure (aucune quantité ajoutée ni déplacée, mais la prise du vélo est encore prescrite en course et masque la première prise de la course)
- **Tickets liés** : 085-e (séance en cours d'un triathlon), BUG-219 ; avis PO `docs/revues/2026-12-11-bug217-219-po.md` § 2

## Étapes
1. Triathlon M avec ravito et horaires, « Démarrer la séance », « Je pars à vélo » à l'heure (36 min).
2. Laisser partir le rappel d'une prise du vélo (56 min) sans répondre ni « Pris » ni « Sauté ».
3. Passer en T2, puis toucher « Je pars courir » (ici à 100 min, la course était prévue à 113 min).
4. Regarder l'écran pendant la course, avant puis après l'heure de la première prise de la course.

## Attendu (avis PO du 11/12/2026)
La prise du vélo encore due en T2 peut être prise en T2 (carte « À prendre », d'accord PO). Après « Je pars courir », elle n'est **ni reportée sur la course ni cumulée** avec la première prise de la course : après le vélo, l'intestin tolère moins bien les gros apports (d'où le plafond de la course), même logique que « n'essaie pas de les compenser en course ».

## Obtenu
- Pas de déplacement ni de fusion : la prise du vélo garde son heure (56 min) et la prise de la course la sienne (115 min, avancée seulement de l'écart du départ) ; le nombre de prises ne change pas (verrouillé par `TriathlonLiveScreenTest` « QA BUG-219 - bike intake still due after Je pars courir - neither moved nor merged into the run »).
- **Mais** la prise du vélo reste `FIRED` et reste la prise courante (`ReminderPlan.current` : la plus ancienne notifiée sans réponse) pendant toute la course. La carte « À prendre » et « Pris » / « Sauté » la proposent toujours. Une fois l'heure de la prise de la course passée, la carte montre encore celle du vélo : la prise de la course n'apparaît qu'après une réponse à celle du vélo, puis elle est aussitôt due. Si l'athlète répond « Pris », il prend donc deux prises à la suite au début de la course.

Sondage (test temporaire retiré, même jeu de données que `TriathlonLiveScreenTest`) :
```
PROBE pos=4                                   (segment en cours : la course)
PROBE current=1 status=FIRED card=DUE         (101 min : prise du vélo toujours « À prendre »)
PROBE intakes=[(1, 56, FIRED), (2, 115, PENDING)]
PROBE later current=1 card=DUE unanswered=0   (125 min : la prise de la course, due depuis 10 min, reste masquée)
PROBE taken=1                                 (bouton « Pris » affiché, pour la prise du vélo)
```

## Cause
`SegmentTimeline.prescribed` ne retire, après « Je pars courir », que les prises **en attente** (`PENDING`) du vélo tombées après l'appui. Une prise déjà notifiée (`FIRED`) « reste affichée » (choix du 085-e, `docs/tests.md` § 147.5). Rien ne la clôt au départ de la course, et `ReminderPlan.current` la fait passer avant toute prise de la course.

## Piste (à trancher par le PO / le développeur)
Au départ de la course (bouton ou passage automatique), clore les prises du vélo encore `FIRED` comme non confirmées (`MISSED`, comme une prise manquée : « ne rattrape pas ») ou les sortir de la prise courante. Rien en natation ni en transition (D3). Ajouter un test contrôleur (Room en mémoire) : rappel du vélo parti sans réponse, « Je pars courir », la carte montre la prise de la course à son heure.
