# Notes de version — Kerozen

Format : une section par version livrée (SemVer, voir `docs/git-workflow.md`) ; `versionCode` d'après `docs/deploiement.md` « Versions ».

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
