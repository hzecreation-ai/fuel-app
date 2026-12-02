# Ticket 097 — Plafond des glucides selon la durée et option « intestin entraîné »

- **Statut** : à faire — décision du porteur (02/12/2026, P2)
- **Taille** : M
- **Dépendances** : 003 (calcul vélo CAL-1), profil (DataStore, export 017), designer (textes)

## Contexte
Source : étude métier du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md`, §1.4 et P2.
Le plafond doux est de 120 g/h pour tout le monde : valeur d'athlètes à l'intestin entraîné (Podlogar 2022, Viribay 2020). À forte intensité ou forte FTP, le moteur vélo monte à 60–115 g/h dès 1 h 30, au-dessus du consensus (risque digestif, R5).

## User story
En tant que cycliste, je veux que la cible ne dépasse pas ce que mon intestin peut absorber pour la durée de ma sortie, afin d'éviter les troubles digestifs ; et si j'ai entraîné mon intestin, je veux pouvoir l'indiquer pour aller plus haut.

## Critères d'acceptation
- [ ] CA1 : plafond par défaut interpolé selon la durée : 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h à partir de 2 h 30 (table paramétrable dans `EngineParameters`, sources en KDoc et `engine/SOURCES.md`).
- [ ] CA2 : réglage du profil « intestin entraîné » (désactivé par défaut, DataStore, export / import 017) ⇒ plafond 120 g/h à partir de 2 h 30.
- [ ] CA3 : cible plafonnée ⇒ `CAPPED_AT_SOFT_CAP` avec un texte qui explique la raison, au tutoiement (designer).
- [ ] CA4 : matrice course / trail inchangée (déjà plafonnée à 90 g/h).
- [ ] CA5 : cas du porteur et cas de référence CAL-1 CA2 (35 g/h) inchangés ; tests du plafond adaptés.
- [ ] CA6 : `ENGINE_VERSION` incrémentée ; séances déjà enregistrées gardent leurs paramètres (PRO-3 CA2) ; D1 vélo mise à jour et revalidée par le porteur.

## Notes
- Tables de calibration inchangées (option A du porteur) ; VI par défaut 1,0 conservé.
- Paliers exacts = choix du projet ; relecture par un diététicien ou médecin du sport avant publication (Q12).
