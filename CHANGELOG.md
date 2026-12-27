# Notes de version — Kerozen

Format : une section par version livrée (SemVer, voir `docs/git-workflow.md`) ; `versionCode` d'après `docs/deploiement.md` « Versions ».

## 1.2.0 — versionCode 3 (test fermé)

Kerozen te rappelle de partir.

### Rappel de départ
- À l'heure prévue d'une séance prête (vélo, course à pied, trail), une notification te propose de la démarrer : « Démarrer » · « Dans 5 min » · « Ne plus rappeler ».
- Tu peux démarrer la séance depuis la notification, sur le téléphone ou sur ta montre, sans ouvrir l'appli ; les horaires des prises partent de ton appui. Rien ne démarre tout seul.
- Sans réponse, le rappel revient toutes les 5 min pendant 1 h. « Ne plus rappeler » l'arrête sans toucher à ta séance.
- Actif par défaut, désactivable dans Réglages › Séances et rappels. Pas de rappel pour la natation ni le triathlon.

## 1.1.0 — versionCode 2 (test fermé)

Le triathlon arrive dans Kerozen.

### Triathlon
- Nouvelle séance Triathlon : formats S, M, L, XXL ou saisie libre de chaque segment (natation, T1, vélo, T2, course).
- Calcul segment par segment : rien pendant la natation ni les transitions ; glucides de la nage reportés sur le vélo, dans son plafond ; course plafonnée à 60 g/h (90 g/h avec l'intestin entraîné).
- Une seule limite de perte d'eau pour tout le triathlon ; si elle risque d'être dépassée, Kerozen te prévient (« bois selon ta soif »).
- Ravito par segment (bidon du vélo, flasque de la course) et horaires des prises sur une frise commune.
- Séance en cours : un appui par sport (« Je pars à vélo », « Je pars courir »), transitions automatiques, horaires recalés si tu es en avance ou en retard ; aucun rappel ni bouton Pris / Sauté pendant la natation et les transitions.
- Bilan du triathlon dans l'historique, boissons comprises ; export et import des séances de triathlon.

### Corrections
- Ravito : pastille « Hors de la cible » quand un plan enregistré s'écarte un peu de la cible ; plafond juste cité pour la course d'un triathlon.
- Séance en cours : double appui sans effet la première minute d'un sport ; une prise du vélo restée sans réponse ne cache plus celle de la course ; notification à jour après une relance de l'appli par Android.

### À savoir
- Les valeurs du triathlon (et de la natation) sont des choix prudents du projet ; elles restent à faire relire par un diététicien du sport.

## 1.0.0 — versionCode 1 (première version publiée)

Première version de Kerozen : l'appli calcule ce qu'il faut prendre pendant l'effort (glucides, eau, sodium) et le rappelle au bon moment. Elle prescrit, elle ne contrôle pas la consommation.

### Sports
- Vélo (avec ou sans capteur de puissance), course à pied, trail et natation (piscine et eau libre).

### Calcul
- Besoins en glucides, eau et sodium selon la durée, l'intensité, le profil de sudation, le poids et la météo (Open-Meteo, ou saisie manuelle sans réseau).
- Plafonds horaires et par prise, conseils avant, après et de récupération.
- Écran « Détail du calcul » et pages « Méthode » sourcées, par sport.
- Calcul entièrement hors ligne.

### Ravitaillement
- Bibliothèque de produits (génériques et marques, favoris, stock), produits maison.
- Proposition automatique du ravito à partir des favoris et du stock, modifiable, enregistrable comme modèle.
- Horaires des prises sous forme de liste et de frise.

### Séance en cours
- Rappels fiables pendant l'effort (notifications, actions depuis la notification), carte « accompagnateur ».
- Séances planifiées, replanification, modification d'une séance enregistrée.

### Intervals.icu
- Connexion par OAuth en lecture seule (calendrier), séances à venir sur l'accueil avec pré-calcul. Aucune écriture vers Intervals.icu (le report des glucides consommés sur l'activité est prévu pour une version future, ticket 048).

### Historique et données
- Historique avec ressenti (effort perçu, forme, digestion).
- Export, import et suppression de toutes les données ; aucune donnée personnelle envoyée hors des services choisis.

### Interface
- Identité visuelle Kerozen (thème, typographie, icône), tutoiement, cibles tactiles adaptées à l'effort, contrastes lisibles en plein soleil.

### Préparé mais non visible
- Base de données en version 10 (segments de séance multisport) et moteur de calcul version 10 (triathlon) : aucun écran n'y donne accès dans cette version.
