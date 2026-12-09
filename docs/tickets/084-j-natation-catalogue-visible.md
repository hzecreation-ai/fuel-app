# Ticket 084-j — Natation visible : onboarding, profil, historique, accueil, icône

- **Statut** : à faire
- **Taille** : S
- **Agent** : developpeur, puis revue + QA, puis recette PO
- **Dépendances** : 084-a à 084-i
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA2 ; décision D6

## Objectif
Rendre la natation choisissable partout, avec son icône originale, et clore le 084.

## Critères d'acceptation
- [ ] CA1 — La natation apparaît dans l'onboarding, le profil (sports pratiqués, sport principal), le choix du sport du formulaire et le filtre de l'historique, avec son libellé et l'**icône originale** de la maquette 084-a (CA2 du 084) ; l'historique et les cartes indiquent la variante (piscine / eau libre) selon la maquette ; titre de l'accueil « tu nages ».
- [ ] CA2 — Le champ provisoire `SportUi.offered` (D6) est **supprimé** avec ses lecteurs (tous les sports sont proposés) ; aucune liste n'a de cas particulier pour la natation.
- [ ] CA3 — Les séances `Swim` / `OpenWaterSwim` d'Intervals.icu apparaissent dans l'accueil et Nouvelle séance (084-h).
- [ ] CA4 — Parcours complets testés (tests de l'appli réelle, `RealAppRule`) : onboarding avec la natation ; séance de piscine 60 min (rien pendant, conseils) ; séance d'eau libre 3 h avec ravitaillement (plan, carte accompagnateur, aucune notification) ; export puis import.
- [ ] CA5 — Accessibilité minimale : libellé de l'icône natation, cibles ≥ 48 dp, contrastes AA.
- [ ] CA6 — **Recette PO** sur les CA1 à CA19 du 084, ainsi que CA21 et CA22 (ajouts PO 08/12) ; CA13 retiré (décision PO 08/12, Q7) (notée dans la fiche 084) ; rappel au porteur de la relecture par un diététicien du sport avant publication (CA20), en particulier la table de sudation, le plafond de 400 mL/h et les seuils « eau chaude ».
- [ ] CA7 — `docs/architecture.md` § 1 (ligne « Sports »), § 4 et § 5.1 (`mainSport` : natation) à jour, ligne d'historique ; `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte ; installation sur le S25.

## Fichiers concernés
`app/.../ui/SportUi.kt`, `res/drawable/ic_sport_swimming.xml` (nom indicatif), `feature/onboarding/`, `feature/profile/ProfileFormFields.kt`, `feature/history/HistoryScreens.kt`, `feature/home/`, formulaire de séance ; tests.

## Hors périmètre
Triathlon (085).

## Notes reportées par la revue + QA du 084-e (08/12/2026)
- **`SessionFormLayout.sportChoices`** (ajoute le sport de la saisie s'il n'est pas offert) : à supprimer avec `SportUi.offered` (CA2), le choix du sport lisant alors tous les sports.
- **Tuiles de sport** : au 084-e, la tuile « Natation » passe sur une 2e rangée pleine largeur ; la maquette 084-a § 1 demande 4 tuiles connectées sur une rangée (« Course à pied » sur 2 lignes), 2 rangées de 2 à 200 %. À vérifier par capture.
- **Icône** : `ic_sport_other` provisoire sur la tuile ; icône originale (CA1). Marques « bassin » / « bouée » des options Piscine / Eau libre non dessinées au 084-e (maquette § 1) ; coche dans le curseur des interrupteurs non reprise (même interrupteur que les Réglages).

## Notes reportées par la revue + QA du 084-f (09/12/2026)
- **Icône** : le bloc « Rien à prendre » du résultat (084-f) porte l'icône du sport, encore `ic_sport_other` (ressemble à un haltère) : l'icône originale (CA1) doit y apparaître aussi ; à vérifier sur les captures `084-f-*`.
- **[BUG-205](BUG-205-natation-hypotheses-du-detail-sans-prise-inexactes.md)** : « Hypothèses retenues » d'une séance sans prise (« la cible est une estimation… », « perte d'eau tolérée ») — à corriger avant ce ticket.
- **Récupération en double** : dans le résultat de la natation, la récupération CAL-3 est dans la liste « Après » (« Dans les 15 min — 24 à 30 g de glucides », puis « Ton repas habituel ») et reste en tête du détail (« Après l'effort … puis un vrai repas »). Pas faux, mais deux formulations du même conseil (« repas habituel » / « vrai repas ») : à trancher avec le PO et le designer (garder, ou retirer le bloc du détail quand le résultat montre la liste « Après »).
- **En-tête** : la maquette § 2 écrit « Natation · Piscine · durée · intensité » ; l'écran montre « Piscine · 1 h 00 » sans l'intensité (comme les autres sports). Écart mineur, à confirmer par le designer.
- **Aide « intestin entraîné » du profil** (`profile_trained_gut_help`, `res/values/strings_trained_gut.xml`) : elle ne parle que du vélo avec capteur de puissance, alors que « intestin entraîné » relève aussi le plafond de la natation en eau libre (90 g/h au-delà de 2 h 30, transmis par `SessionForm` depuis le 084-f). À mettre à jour avant que la natation soit visible ; proposition du PO (relecture du 084-f, Q1) : « … À vélo avec capteur de puissance, ta cible peut alors monter jusqu'à %2$s g/h à partir de %3$s h %4$s, au lieu de %1$s g/h ; en natation en eau libre, jusqu'à 90 g/h au-delà de 2 h 30. » (valeurs de la natation passées en arguments, lues dans les règles du sport).
