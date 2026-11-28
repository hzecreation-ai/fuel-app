# Ticket 022 — Accueil : « Séances à venir » depuis Intervals.icu

- **Statut** : à faire — **prioritaire** (demande du porteur, 28/11/2026), à traiter juste après la revue + QA du 014, avant le 015
- **Taille** : S
- **Dépendances** : 018 (client Intervals.icu, coffre, `SessionPrefill`), 010 (Nouvelle séance)
- **Réf.** : INT-1

## Besoin (porteur)
Voir directement sur l'accueil ses prochaines séances d'entraînement planifiées dans Intervals.icu, **sans calcul affiché**, pour lancer un calcul en un geste sans rien saisir.

## User story
En tant que sportif connecté à Intervals.icu, je veux voir sur l'accueil une section « Séances à venir » listant mes séances planifiées, afin d'ouvrir le calcul d'une séance d'un seul appui, déjà pré-rempli.

## Critères d'acceptation
- [ ] CA1 : si une clé Intervals.icu est enregistrée, l'accueil affiche une section « Séances à venir (Intervals.icu) » avec les séances planifiées des 7 prochains jours (même source et mêmes règles que la liste du 018 : entraînements et courses A/B/C), triées par date.
- [ ] CA2 : chaque ligne montre seulement les infos de la séance : jour et heure, nom, sport, durée, intensité (IF ou niveau) — **aucun résultat de calcul** (ni glucides, ni eau, ni sodium).
- [ ] CA3 (précisé par le porteur, 28/11/2026) : un appui sur une séance **ouvre directement l'écran Résultat**, calculé automatiquement à partir des données Intervals.icu (sport, durée, IF ou niveau, travail prévu) + profil + météo (récupérée automatiquement si la position est déjà autorisée, sinon valeurs par défaut signalées) — **pas** de passage par le formulaire Nouvelle séance. L'écran affiche glucides, eau, sodium, avertissements, récupération et « Comment c'est calculé », comme au 010.
- [ ] CA3b : depuis ce résultat, « Modifier les paramètres » ouvre le formulaire pré-rempli (même `SessionPrefill` que le 018 ; travail prévu effacé si l'utilisateur modifie durée/IF — BUG-024) ; « Enregistrer » crée la séance (origine `INTERVALS`, id externe) puis permet « Composer le ravito ».
- [ ] CA3c : si une donnée indispensable manque (durée absente, sport non pris en charge, FTP nécessaire mais absente…), l'appui ouvre le formulaire pré-rempli avec les champs « À compléter » au lieu du résultat.
- [ ] CA4 : une séance Intervals déjà enregistrée dans l'appli (même id externe) est signalée (« déjà enregistrée ») et ouvre la séance existante plutôt qu'un doublon.
- [ ] CA5 : sans clé : la section n'apparaît pas (ou une ligne discrète « Connecter Intervals.icu » vers Réglages). Hors ligne / erreur / 401 : message court non bloquant, le reste de l'accueil fonctionne ; dernier résultat affiché depuis un cache mémoire de la session si disponible.
- [ ] CA6 : chargement à l'ouverture de l'accueil et au retour au premier plan, au plus une requête par minute (pas d'appel à chaque recomposition) ; tirer pour rafraîchir ou bouton « Actualiser ».
- [ ] CA7 : la clé n'apparaît nulle part (états, logs, SavedStateHandle) ; aucune donnée Intervals n'est stockée en base tant que l'utilisateur n'enregistre pas la séance.
- [ ] Accessibilité (≥ 48 dp, une ligne lue d'un seul tenant par TalkBack), mode sombre, textes FR dans strings.xml ; tests ViewModel (MockEngine) et Compose.

- [ ] CA8 (porteur, 28/11/2026) : sur l'accueil, chaque bloc de séance affiche son origine : **icône Intervals.icu** pour les séances venant d'Intervals.icu, rien (ou icône neutre) pour celles créées à la main ; TalkBack l'annonce. **Décision du porteur (28/11) : logo officiel Intervals.icu utilisé pour l'instant (usage personnel)** ; le développeur vérifie quand même les conditions d'utilisation et les note dans le ticket, sans changer cette décision ; à revoir avant publication (ticket 021). Voir `docs/design/022-accueil-seances-a-venir.md`.

## Hors périmètre
Calcul automatique affiché sur l'accueil (refusé par le porteur), notifications de nouvelles séances, synchronisation en arrière-plan.
