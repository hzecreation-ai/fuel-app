# Ticket 126 — Rappel de départ : notification « Démarrer » à l'heure prévue

- **Statut** : **en revue** (27/12/2026) — revue + QA verte et essai 126-f réussi ; Q126-2 corrigée et rappel de départ annoncé sur l'accueil du site à la demande du porteur (voir « Correctif Q126-2 et site ») ; PR à ouvrir avec l'accord du porteur

> **Décision du porteur du 27/12/2026 sur la maquette** (`docs/design/126-rappel-de-depart.md`) : « Oui, défauts OK ». Donc :
> 1. Libellés **A** : « Démarrer » · « Dans 5 min » · « Ne plus rappeler », avec repli **C** « Stop rappels » en 3e action si la capture du S25 montre une coupe.
> 2. Fin des relances : 1 h après l'heure prévue ; le rappel de 9:00 annonce le dernier, notification retirée à 9:05 ; « Dans 5 min » ne repousse pas la limite ; balayer = « Dans 5 min ».
> 3. Confirmation après « Démarrer » : « C'est parti · 1re prise à 8:20 », une vibration, retirée après 2 min (téléphone et montre).
> 4. Natation (piscine et eau libre) et triathlon : pas de rappel de départ.
> 5. Un seul interrupteur « Rappel de départ », actif par défaut, dans le menu Réglages, groupe « Séances et rappels » (pas dans « Rappels & batterie »).
- **Taille** : M
- **Agents** : product-owner (ce cadrage, recette), designer-ux (maquette de la notification, de sa version montre et du réglage), architecte (alarme de départ, démarrage depuis une notification, canal), developpeur, qa (revue + QA)
- **Dépendances** : 015 (séance en cours, `LiveSessionController.start`), 040 (séance « prête » et ▶ de l'accueil, `PlannedSessionStart.canStart`), 023 (séance modifiée, « à recalculer »), 016 (« Je l'ai faite », `recordAsDone`), BUG-155 (annuler un démarrage, `cancelStart`), 084-g (sport sans rappel pendant l'effort), 085-e (triathlon en séance) ; ADR 003 (alarmes exactes) ; protocole de relais Garmin du 002 (RAP-2, non encore exécuté sur appareil)
- **Version visée** : après la 1.1.0 (1.2.0 proposée, au choix du porteur)
- **Hors périmètre** : appli montre ou intégration Garmin (RAP-4) ; démarrage automatique sans appui ; rattrapage des prises « manquées » avant l'appui ; rappel « prépare ton ravito » la veille ou avant le départ ; rappel de départ d'un triathlon et d'une natation (voir D3, question 4) ; réglage du rappel séance par séance (question 6) ; tout changement du moteur et de ses règles

> **Besoin validé par le porteur le 27/12/2026** (il prime sur le reste du ticket). Contexte : sortie vélo de 4 h testée sur le terrain. Séance et ravito programmés la veille pour 8 h ; il a dû penser lui-même à ouvrir l'appli et à appuyer sur « Commencer ».
> 1. Une séance programmée avec un ravito défini déclenche automatiquement une notification à l'heure de départ.
> 2. Bouton « Démarrer » dans la notification : lance la séance sans ouvrir l'appli.
> 3. Avec montre : même notification relayée, démarrage depuis la montre sans sortir le téléphone (pas d'appli montre, seulement le relais des notifications, RAP-2 ; appareils : Forerunner 265S et Edge 1030). Sans montre : même chose sur le téléphone.
> 4. L'échéancier part à l'heure de l'appui, pas à l'heure prévue. Rien ne démarre tout seul.
> 5. Sans appui, la notification reste affichée et relance **toutes les 5 min** (le porteur a corrigé une proposition de relance unique à 10 min).
> 6. Séance déplacée, supprimée ou démarrée avant l'heure : le rappel suit ou disparaît.
> 7. Actif par défaut, désactivable dans les Réglages.
>
> **Précision du porteur du 27/12/2026** (ses mots : « dans la notif, on met 3 option, demarrer, relancer, et annuler pour annuler la seance! pas pour supprimer la seance mais ça va seulement annuler les relance.. ») :
> 1. **Démarrer** : lance la séance (inchangé), en premier.
> 2. **Relancer** : ferme la notification et la fait revenir 5 min après (interprétation à confirmer sur la maquette). La relance automatique toutes les 5 min sans appui reste valable.
> 3. **Annuler** : arrête les relances de cette séance. La séance et son ravito restent programmés et démarrables depuis l'appli. Rien n'est supprimé.
> Les libellés exacts sont tranchés par le porteur sur la maquette (proposition du PO en D2).

## Contexte

Aujourd'hui (code lu le 27/12/2026) :
- une séance se démarre seulement à la main : ▶ de la carte de l'accueil (ticket 040) qui ouvre l'écran « prête », puis « Démarrer » ; ou « Démarrer la séance » de l'écran Horaires. Les deux passent par `rememberStartSession` puis `LiveSessionController.start` (autorisation des notifications sur Android 13+, alarmes exactes des prises, service de premier plan) ;
- l'échéancier des prises est calculé à partir de `startedAt` (heure de l'appui), jamais de `plannedStartAt` : le point 4 du besoin est déjà vrai, il faut le garder ;
- aucune alarme n'existe avant le démarrage : `ReminderScheduler` ne programme que des rappels de prise d'une séance démarrée, et `BootReceiver` ne reprogramme que ceux d'une séance `RUNNING` ;
- notifications : canal « Prises » (haute importance, son + vibration, relayé sur la montre) et canal « Séance en cours » (silencieux, `setLocalOnly`, **non relayé**, voir CA9).

### D1 — « Séance programmée avec un ravito défini » dans les termes de l'appli
Une séance **a droit à un rappel de départ** si, au moment où l'alarme est posée **et** au moment où elle sonne, **toutes** ces conditions sont vraies :
1. elle est **prête à démarrer** au sens de `PlannedSessionStart.canStart` (la même règle que l'icône ▶ de l'accueil) : statut `PLANNED`, `SessionCapabilities.canStart`, plan de ravito **et** horaires des prises enregistrés et à jour (pas « à recalculer », ticket 023), pas « rien pendant » (`nothingDuring`) ;
2. c'est une **séance simple** (`SessionFormat.SINGLE`) d'un sport **avec rappels pendant l'effort** (`Sport.remindersDuringEffort` vrai : vélo, course, trail) — voir D3 ;
3. son heure de départ prévue (`plannedStartAt`) est **dans le futur** au moment où l'alarme est posée (une séance enregistrée après son heure n'a pas de rappel : l'athlète a l'appli dans la main).

Séance venue d'Intervals.icu : **pas de cas particulier**. Une séance Intervals.icu seulement affichée (non enregistrée, sans ravito) n'a pas de rappel ; une fois calculée, enregistrée avec son ravito et ses horaires, elle a son rappel comme toute autre séance, à **son** `plannedStartAt` dans l'appli. Un déplacement fait seulement dans Intervals.icu ne déplace pas le rappel tant que la séance de l'appli n'est pas modifiée (à confirmer par l'architecte : l'appli ne resynchronise pas, à ma connaissance, une séance déjà enregistrée).

Conséquence voulue : une séance sans horaires des prises n'a **pas** de rappel (pas d'horaires générés en silence : décision du porteur du 30/11/2026 au 040). Voir question 5.

### D2 — Trois actions et arrêt des relances (précision du porteur du 27/12 ; limite proposée par le PO, à trancher : questions 1 et 2)
**Trois actions, dans cet ordre** (décision du porteur) : **Démarrer**, **Relancer**, **Annuler** (libellés à trancher sur la maquette, voir plus bas).
- **Démarrer** : démarre la séance (CA8).
- **Relancer** : retire la notification tout de suite (plus de son) et la fait revenir **5 min après l'appui**. C'est un « pas encore » volontaire ; il ne change pas la limite (ci-dessous) : la dernière relance reste à H+60, quel que soit le nombre d'appuis.
- **Annuler** : arrête **les relances de cette séance** et retire la notification, **sans rien changer à la séance** (ni supprimée, ni marquée faite, ni déplacée ; ravito et horaires gardés ; ▶ toujours disponible sur l'accueil).
- **Sans appui** : relance automatique toutes les 5 min (besoin, point 5), comme si « Relancer » avait été appuyé.
- **Balayage** de la notification (téléphone, ou « effacer » sur la montre) : **n'arrête pas** les relances (la relance suivante la réaffiche) ; il vaut « Relancer ». Raison : un balayage involontaire (poche, gants, montre qui efface au poignet) ne doit pas faire perdre le rappel ; l'arrêt volontaire a son action explicite.

**Limite si l'athlète ne touche à rien (défaut recommandé)** : relances pendant **1 h au plus après l'heure prévue**, jamais au-delà de la fin prévue de la séance.
- Rythme : notification à l'heure prévue (H), puis relance (son + vibration) à H+5, H+10… jusqu'à **H+60 inclus**, soit 12 relances au plus ; si la séance dure moins d'1 h, dernière relance au plus tard à sa fin prévue (`plannedStartAt + durée`). Après « Relancer », la relance suivante tombe 5 min après l'appui, mais jamais après cette limite.
- Après la dernière relance : la notification est **retirée** (ni son, ni reste dans le volet). La séance reste `PLANNED`, son ▶ reste sur l'accueil (une séance du jour à l'heure dépassée garde ▶, décision du porteur du 30/11/2026), elle passera « Pas démarrée » le lendemain comme aujourd'hui.

**Libellés (proposition du PO, contrainte : courts pour la montre et pour trois boutons côte à côte dans une notification Android, environ 12 à 16 caractères au plus chacun)** :
| Action | Mot du porteur | Proposé (défaut) | Alternatives | Pourquoi |
|---|---|---|---|---|
| 1 | Démarrer | **Démarrer** (8) | — | Même mot que l'écran « prête » et ▶. |
| 2 | Relancer | **Dans 5 min** (10) | « Relancer » (8), « Plus tard » (9) | « Relancer » peut se lire « relancer la séance » (redémarrer) ; « Plus tard » ne dit pas quand. « Dans 5 min » dit exactement ce qui se passe. |
| 3 | Annuler | **Ne plus rappeler** (16) | « Stop rappels » (12), « Pas aujourd'hui » (15), « Annuler » (7) | « Annuler » se lit « annuler la séance » (ce qu'il ne fait pas, le porteur l'a précisé lui-même). « Ne plus rappeler » dit que seul le rappel s'arrête ; si la maquette montre qu'il est tronqué sur le S25 ou la montre, « Stop rappels ». |


Pourquoi 1 h (cas réels) :
- **Départ retardé de 20 min** (pluie, groupe en retard, crevaison au garage) : couvert largement, 4 relances, puis « Démarrer » au vrai départ.
- **Sortie annulée** : un appui sur « Annuler » (« Ne plus rappeler »), depuis le téléphone ou la montre.
- **Pas encore prêt** (on gonfle les pneus) : « Relancer » (« Dans 5 min ») coupe le son tout de suite, le rappel revient 5 min après.
- **Téléphone dans la poche, parti sans appuyer** : la relance vibre au poignet (montre) ou dans la poche dans les 5 min ; si l'athlète ne réagit toujours pas en 1 h, c'est qu'il ne veut pas ou ne peut pas suivre la séance (ou l'a oubliée en route) : continuer à sonner 4 h pendant l'effort serait du bruit, qui pousse à couper toutes les notifications de l'appli, y compris les rappels de prise des prochaines sorties.
- **Gants** : on agit depuis la montre (actions relayées, à vérifier : CA9) ; sinon, une relance de plus ne coûte rien.
- Justesse : démarrer tard n'a **aucun risque pour la santé** (R5), parce que l'échéancier part de l'appui et que rien n'est rattrapé : on ne prescrit jamais une prise en double pour « rattraper » la première heure. Au pire, l'athlète qui démarre au bout de 50 min de selle a une 1re prise un peu tardive ; c'est le comportement prudent (sous-alimenter un peu, jamais surcharger l'intestin).

Alternatives :
- **A1 — 30 min** (6 relances) : moins de bruit, mais un départ retardé de 35 à 45 min (attendre la fin d'une averse) n'est plus couvert. À préférer si le porteur trouve 12 relances trop insistantes.
- **A2 — jusqu'à la fin prévue de la séance** : jamais de rappel perdu, mais 48 relances pour une sortie de 4 h jamais démarrée, pendant l'effort, au poignet. Déconseillé.
- **A3 — « Relancer » repousse la limite** (chaque appui donne 1 h de plus) : déconseillé, les relances ne s'arrêteraient jamais pour qui appuie machinalement.

### D3 — Natation et triathlon : pas de rappel de départ dans ce ticket (à trancher : question 4)
- **Natation** (`Sport.remindersDuringEffort = false`) : seule l'eau libre avec ravitaillement se démarre (084-g, CA5 bis), et la séance en cours n'envoie **aucune** notification (choix validé le 08/12/2026). Au départ, le nageur est dans l'eau ou en combinaison, sans téléphone ; c'est l'accompagnateur qui tient la carte. Un rappel qui sonne toutes les 5 min au bord de l'eau contredit ce choix « aucune notification » et ne sert à personne. **Défaut : pas de rappel.** Alternative : rappel quand même (l'accompagnateur démarre), sans relance.
- **Triathlon** (`SessionFormat.MULTISPORT`) : la séance démarre par la natation (085-e : « Démarrer la séance » démarre la natation). À l'heure prévue, l'athlète est dans le sas ou dans l'eau ; le téléphone est dans le sac de transition ou chez un proche, la montre en mode multisport. Un rappel à H sonne trop tard pour servir, et ses relances sonneraient dans le sac pendant toute la natation. **Défaut : pas de rappel de départ pour un triathlon.** Ce dont un triathlète aurait besoin, c'est plutôt un rappel **avant** le départ (« démarre la séance avant d'entrer dans l'eau »), qui est un autre besoin (idée de ticket ultérieur, non créé).

## Critères d'acceptation

### Programmation du rappel
- [ ] **CA1 — Rappel posé** : pour une séance qui a droit au rappel (D1) et avec le réglage actif (CA12), une alarme de départ est posée à `plannedStartAt` dès que la séance devient éligible (horaires enregistrés, séance enregistrée ou modifiée). Test : séance vélo prévue demain 8:00 avec ravito et horaires ⇒ une alarme de départ à 8:00 ; même séance sans horaires, « à recalculer », « rien pendant », natation, triathlon, ou déjà passée ⇒ aucune alarme de départ.
- [ ] **CA2 — Fiabilité** : même mécanisme que les rappels de prise (ADR 003 : alarme exacte, repli `setWindow` sans l'autorisation « Alarmes et rappels », mode dégradé déjà signalé sur l'écran « Rappels & batterie ») ; l'alarme de départ est reprogrammée après redémarrage du téléphone, mise à jour de l'appli, changement d'heure ou de fuseau, retour de l'autorisation des alarmes exactes, et restauration d'une sauvegarde. Tests JVM/Robolectric de chacun de ces chemins.
- [ ] **CA3 — Le rappel suit la séance** (besoin, point 6) :
  - séance **déplacée** (nouvelle heure ou nouveau jour, ticket 023) ⇒ l'alarme suit la nouvelle heure ; si une notification de départ est affichée, elle est retirée et le cycle repart à la nouvelle heure ;
  - séance **supprimée**, **marquée faite** (« Je l'ai faite », `recordAsDone`), devenue **non éligible** (ravito modifié ⇒ « à recalculer », horaires effacés, passée en « rien pendant ») ⇒ alarme annulée et notification retirée ; elle revient si la séance redevient éligible avant son heure ;
  - séance **démarrée avant l'heure** (▶ de l'accueil, écran Horaires) ⇒ alarme annulée, aucune notification de départ ;
  - « Supprimer toutes mes données » ⇒ toutes les alarmes de départ annulées ;
  - **démarrage annulé** (BUG-155, `cancelStart`) après un départ par la notification ⇒ **pas** de nouveau rappel ce jour-là (l'athlète a déjà agi ; ▶ reste sur l'accueil).
  Un test par cas.
- [ ] **CA4 — Plusieurs séances** : chaque séance éligible a son propre rappel (identifiant distinct). Si une autre séance est **en cours** à l'heure du rappel, aucune notification de départ ne s'affiche (la séance en cours a la priorité ; ▶ reste sur l'accueil).

### Notification et relances
- [ ] **CA5 — Notification à l'heure** : à `plannedStartAt` (dérive ≤ 1 min avec l'autorisation des alarmes exactes, comme RAP-1 CA2), notification haute importance (son + vibration), visible écran verrouillé, titre et texte ≤ 40 caractères chacun (RAP-2 CA2), tutoyée, avec **trois actions dans cet ordre** : « Démarrer », « Relancer », « Annuler » (libellés finaux choisis par le porteur sur la maquette ; proposition du PO : « Démarrer », « Dans 5 min », « Ne plus rappeler », D2). Les trois libellés tiennent en entier, sans troncature, sur le S25 en police par défaut (capture) ; sur la montre, l'essai CA11 le note. Textes à fixer par le designer ; proposition du PO : titre « Départ prévu à 8:00 », texte « Sortie longue · appuie sur Démarrer » (nom de la séance tronqué si besoin, jamais l'heure). Aucun chiffre de dose dans la notification.
- [ ] **CA6 — Relances** (besoin, point 5 ; durée selon la décision du porteur, défaut D2) : sans appui, la même notification est relancée (son + vibration) toutes les 5 min, de H+5 à H+60 au plus, et jamais après la fin prévue de la séance ; une seule notification visible à la fois (la relance remplace la précédente, pas d'empilement ni de regroupement système). Après la dernière relance, la notification est retirée. Test avec horloge simulée : 12 relances au plus pour une séance de 4 h, 8 au plus (H+5 à H+40) pour une séance de 40 min, aucune après « Démarrer » ou « Annuler ».
- [ ] **CA7 — « Annuler »** (« Ne plus rappeler ») : arrête les relances **de cette séance seulement** et retire la notification, sur le téléphone comme depuis la montre ; la séance reste `PLANNED`, inchangée (plan, ravito, horaires, heure), ▶ toujours sur l'accueil et « Démarrer » de l'écran « prête » fonctionne ; les rappels de départ des autres séances ne changent pas. Tests : séance et prises identiques avant / après l'appui (comparaison des lignes Room), aucune alarme de départ restante pour cette séance, celles d'une autre séance intactes.
- [ ] **CA7 bis — « Relancer »** (« Dans 5 min ») : retire la notification tout de suite (plus de son) et la réaffiche, avec son et vibration, 5 min après l'appui ; la limite reste celle de CA6 (calculée depuis l'heure prévue, jamais repoussée par l'appui). Le **balayage** vaut « Relancer » : il n'arrête pas les relances (D2). Tests avec horloge simulée : appui à H+2 ⇒ relance à H+7 ; appui à H+58 ⇒ aucune relance après H+60 ; balayage à H+3 ⇒ relance à H+5 ou H+8 (au choix de l'architecte, écrit dans le ticket).

### Démarrer sans ouvrir l'appli
- [ ] **CA8 — « Démarrer »** (besoin, points 2 et 4) : l'appui démarre la séance **sans ouvrir l'appli** ni déverrouiller l'écran si Android le permet (voir points pour l'architecte), par le **même chemin** que le ▶ de l'accueil (`LiveSessionController.start` : réglages figés, alarmes des prises, service de premier plan, verrou anti double démarrage) ; `startedAt` = heure de l'appui ; aucune prise n'est avancée ni ajoutée pour « rattraper » le retard. La notification de départ disparaît. Cas d'erreur : séance devenue non éligible entre-temps, ou autre séance en cours ⇒ rien ne démarre et une notification courte le dit (texte du designer ; proposition : « Séance non démarrée » / « Ouvre Kerozen pour voir pourquoi »). Tests : démarrage par l'action à H+0 et à H+25 (première prise calée sur l'appui), double appui (un seul démarrage), séance devenue « à recalculer », autre séance en cours.
- [ ] **CA9 — Confirmation au poignet** : la notification « Séance en cours » n'est pas relayée sur la montre (canal silencieux, `setLocalOnly`) ; l'athlète qui appuie sur « Démarrer » depuis la montre doit savoir que c'est parti. Défaut proposé : une notification courte sur le canal du rappel de départ, une seule vibration, retirée seule après 2 min : « C'est parti » / « 1re prise à 8:20 » (heure réelle de la 1re prise de l'échéancier). À valider dans la maquette.
- [ ] **CA10 — Sans autorisation des notifications** (Android 13+, refusée) : aucune notification de départ ne peut s'afficher ; rien ne plante, rien ne démarre. L'écran « Rappels & batterie » le dit déjà pour les rappels de prise ; ajouter le rappel de départ à sa phrase (texte du designer).

### Montre et compteur (RAP-2)
- [ ] **CA11 — Relais Garmin** (besoin, point 3) : sur le S25 couplé à la Forerunner 265S puis à l'Edge 1030, **hors activité** (montre au poignet, aucune activité lancée) **et** pendant une activité déjà lancée : la notification de départ et ses relances arrivent ; noter si les trois actions sont proposées, dans quel ordre, si leurs libellés sont lisibles en entier et si elles marchent ; noter la latence et le texte affiché. **[INCERTAIN]** : le relais des actions n'a jamais été vérifié sur ces appareils (protocole du 002 reporté) ; si un appareil ne propose pas les actions, la limite est écrite dans le ticket et dans l'aide (RAP-2 CA3), sans contournement. Résultat écrit dans la section « Essai sur appareil » de ce ticket. **Non vérifié sur appareil** tant que l'essai n'est pas fait.

### Réglage
- [ ] **CA12 — Réglage** (besoin, point 7) : interrupteur « Rappel de départ » dans les Réglages (emplacement et texte d'aide par le designer, par exemple dans « Rappels & batterie »), **actif par défaut** (installation neuve et mise à jour). Le couper annule toutes les alarmes de départ et retire une notification affichée ; le rallumer reprogramme les séances éligibles à venir. Le réglage est repris par l'export / la restauration si les autres réglages le sont (architecte). Tests.

### Textes et aide
- [ ] **CA13 — Textes** : tutoiement partout ; aucun chiffre de dose ; pas d'emoji ni de caractère spécial en début de titre (rendu Garmin, design 015) ; chaînes dans un fichier de ressources dédié. Aide du site (`site/aide.html`) et page d'aide des rappels de l'appli : une phrase sur le rappel de départ, le réglage pour le couper et le réglage Garmin « notifications hors activité » (texte du designer, relu par le PO).
- [ ] **CA14 — Pas de démarrage tout seul** (besoin, point 4) : aucun chemin du code ne passe une séance `RUNNING` sans un appui de l'athlète (notification, montre, ▶ ou écran Horaires). Test : alarme de départ puis 60 min sans appui ⇒ séance toujours `PLANNED`, aucune alarme de prise posée, aucun service de premier plan.

### Clôture
- [ ] **CA15 — Revue + QA verte** : suite Gradle habituelle verte, CI verte ; captures de la notification (téléphone verrouillé, volet déplié) et du réglage, clair et sombre ; essai sur le S25 avec une vraie séance du lendemain (alarme posée la veille, téléphone écran éteint toute la nuit) et relais sur au moins un appareil Garmin (CA11).

## Questions pour le porteur
1. **Limite si tu ne touches à rien** : défaut **1 h après l'heure prévue** (12 relances au plus, jamais après la fin prévue), « Relancer » ne repousse pas cette limite, le balayage vaut « Relancer ». Alternatives : 30 min ; ou jusqu'à la fin prévue (déconseillé). *(D2)*
2. **Libellés des trois actions** (sur la maquette) : défaut **« Démarrer » · « Dans 5 min » · « Ne plus rappeler »** (repli « Stop rappels » si tronqué). Alternatives : tes mots « Relancer » et « Annuler », plus courts mais ambigus (« relancer la séance », « annuler la séance »). *(D2)*
3. **Confirmation au poignet** après « Démarrer » (« C'est parti · 1re prise à 8:20 », une vibration, retirée après 2 min) : défaut **oui**. Alternative : rien (on se fie à l'absence de relance). *(CA9)*
4. **Natation et triathlon** : défaut **pas de rappel de départ** dans ce ticket. Alternative : rappel aussi pour l'eau libre et le triathlon, sans relance. *(D3)*
5. **Séance avec ravito mais sans horaires enregistrés** : défaut **pas de rappel** (même règle que ▶, décision du 30/11). Alternative : rappel qui ouvre l'écran Horaires au lieu de démarrer (plus de travail, et contraire à « rien n'est généré en silence »).
6. **Réglage** : défaut **un seul interrupteur global** dans les Réglages. Alternative : en plus, un interrupteur par séance (sur la carte ou l'écran Horaires), plus tard si le besoin se présente.

## Points pour l'architecte
1. **Démarrage depuis une action de notification** sans ouvrir d'activité : `BroadcastReceiver` (comme `NotificationActionReceiver`) qui appelle `LiveSessionController.start` puis lance le service de premier plan. Vérifier l'exemption Android 12+ au démarrage d'un service de premier plan depuis l'arrière-plan (interaction de l'utilisateur avec une notification) et le type `specialUse` (ADR 003) ; vérifier le cas écran verrouillé (Samsung peut demander le déverrouillage pour une action : `setAuthenticationRequired(false)` ?) et le cas d'une action venue de la montre.
2. **Autorisation des notifications** : aujourd'hui demandée au « Démarrer » de l'écran ; sans elle, pas de rappel de départ du tout (CA10). Faut-il la demander à l'enregistrement des horaires ? (à voir avec le designer, sans écran de plus si possible).
3. **Canal** : canal dédié « Départ » (haute importance) recommandé par le PO, pour que l'athlète puisse le régler à part dans Android et dans Garmin Connect, et pour ne pas mélanger avec `cancelReminders` qui vide le canal « Prises ». À trancher.
4. **Alarmes** : une alarme de départ par séance (clé distincte des prises, par exemple `fuel://departure/<id>`), plus les relances ; reprogrammation au démarrage du téléphone, à la mise à jour, au changement de fuseau, à la restauration (CA2). Pour toutes les séances futures, ou seulement les prochaines 24 / 48 h (nombre d'alarmes) ?
5. **Point d'entrée unique** de « séance modifiée / supprimée / démarrée / faite / non éligible » pour reposer ou annuler le rappel (CA3), plutôt qu'un appel dans chaque écran.
6. **Intervals.icu** : confirmer qu'une séance déjà enregistrée n'est jamais déplacée par une resynchronisation (D1).
7. Mise à jour de `docs/architecture.md` § 9 (rappel de départ) et éventuel avenant à l'ADR 003.

## Points pour le designer
1. Maquette de la notification : verrouillée, volet déplié, relance, confirmation (CA9), erreur (CA8) ; version **montre** (Forerunner 265S, écran rond) et **compteur** (Edge 1030) : titre qui se suffit à lui-même, ≤ 40 caractères, actions lisibles.
2. Libellés des **trois** actions (ordre imposé : Démarrer, Relancer, Annuler) : montrer sur la maquette la proposition du PO (« Démarrer » · « Dans 5 min » · « Ne plus rappeler ») **et** les mots du porteur (« Relancer », « Annuler »), en largeur réelle d'une notification Android du S25 (trois boutons côte à côte) et sur la montre, pour que le porteur tranche ; vérifier qu'aucun libellé n'est tronqué (repli « Stop rappels »).
3. Réglage « Rappel de départ » : emplacement, texte d'aide d'une ligne (« Une notification à l'heure prévue, avec Démarrer. »).
4. Phrase de l'aide (appli et site) et de l'écran « Rappels & batterie » (CA10, CA13).

## Recette PO
(à remplir avant clôture)

## 126-a — prototype (developpeur, 27/12/2026)
- **Statut 126-a** : **essais faits par le porteur le 27/12/2026** (voir « Essai sur appareil » ci-dessous) ; prototype jetable, non destiné à `develop`.
- Branche `feature/126-a-prototype`. Code **jetable**, uniquement dans le source set `debug` (`app/src/debug/kotlin/app/fuel/debug/departure/`, `app/src/debug/AndroidManifest.xml`, deux icônes) : rien dans `main` ni dans la release. À supprimer avec 126-d.
- **Écran de test** : l'écran de PoC du ticket 002 n'existe plus (retiré au 015). L'accès se fait par une icône **« Départ (essai) »** dans le lanceur du téléphone, présente seulement avec « Kerozen dev » ; sinon `adb shell am start -n com.hze.kerozen.debug/app.fuel.debug.departure.DepartureTestActivity`.
- **Réglages de l'écran** : premier tir dans 1 min (défaut) ou 15 s ; relance toutes les 1 min (essai, défaut) ou 5 min (G4) ; variante V-upd (même id, texte « · relance n ») ou V-new (`cancel` puis `notify`) ; interrupteur 3e action « Ne plus rappeler » / « Stop rappels » (repli C). Boutons Programmer, Arrêter le test, Effacer le journal ; état des autorisations et journal affichés.
- **Notification** : canal « Départ (essai) » (haute importance, son et vibration), titre « Départ prévu à HH:MM », texte « Sortie vélo · 2 h 30 », actions dans l'ordre « Démarrer » · « Dans 5 min » · « Ne plus rappeler », icônes lecture / snooze / cloche barrée, `setAuthenticationRequired(false)`. Alarme `setExactAndAllowWhileIdle` (repli `setWindow`), comme les rappels de prise. 12 relances au plus.
- **Récepteur de test** : ne démarre aucune séance. Il journalise l'action, tente `startForegroundService` d'un service `specialUse` arrêté au bout de 10 s (`FGS_OK` / `FGS_REFUSED`), publie « Reçu : <action> » sur le même canal (relayable). « Démarrer » et « Ne plus rappeler » arrêtent les relances ; « Dans 5 min » retire la notification et reprogramme la relance **après l'intervalle choisi** (1 min en essai, 5 min sinon). Un balayage est journalisé (`DISMISSED`) et n'arrête pas les relances.
- **Journal** : `adb logcat -s FuelDeparture` ; CSV `adb shell run-as com.hze.kerozen.debug cat files/departure_test/departure_log.csv` (colonnes `wall;elapsed_ms;event;detail` ; événements `TEST_START`, `SCHEDULED`, `FIRED`, `RELAUNCH` avec `drift_ms`, `ACTION`, `FGS_REQUESTED`, `FGS_OK`, `FGS_REFUSED`, `FGS_STOPPED`, `DISMISSED`, `TEST_STOP`). Le CSV du PoC 002 n'existe plus : nouveau fichier, hors de `files/reminders/` que le ménage du démarrage efface.
- **APK** : `app/build/outputs/apk/debug/app-debug.apk` (`./gradlew :app:assembleDebug`).
- **Tests** : `./gradlew :app:testDebugUnitTest --tests 'app.fuel.debug.departure.*'` (3 tests : ordre et libellés des actions, repli « Stop rappels », icônes, authentification non requise, titre et texte ≤ 40 caractères).

## Essai sur appareil — 126-a (porteur, 27/12/2026, S25 + Forerunner 265S + Edge 1030)
Prototype debug `feature/126-a-prototype` (f1f92a9b), relance réglée à 1 min pour l'essai (5 min en réel), variante V-upd (même id). Journal `FuelDeparture` relu par le chef de projet.

| Essai | Résultat |
|---|---|
| G1-a/b — S25, volet et écran verrouillé | ✅ 3 actions affichées, libellés A **en entier** (« Démarrer » · « Dans 5 min » · « Ne plus rappeler ») : repli C inutile |
| Exactitude | ✅ premier tir à 7 ms, relances à 2–7 ms (alarme exacte) |
| G1-c — 265S hors activité | ✅ notification et actions relayées. Ordre sur la montre : « Ignorer » (Garmin) · **« Démarrer »** · « Dans 5 min » · « Ne plus rappeler » · « Bloquer l'app » (Garmin) |
| G3 — actions depuis la 265S, téléphone verrouillé en poche | ✅ « Démarrer » reçu en < 1 s, `FGS_OK` (démarrage du service de premier plan accepté) ; « Dans 5 min » : la notification revient ; « Ne plus rappeler » : relances arrêtées |
| G6 — balayage sur le téléphone | ✅ `DISMISSED` journalisé, la relance suivante revient (balayer = « Dans 5 min ») |
| G1-e/f — Edge 1030 | ❌ **aucune notification reçue**, hors activité **et pendant une activité lancée** (essai refait par le porteur), réglages Garmin Connect et Edge vérifiés par le porteur. Cause inconnue (pas propre aux actions : même le texte n'arrive pas). Limite à écrire dans l'aide (RAP-2 CA3) |
| G1-d — 265S pendant une activité ; G2 revibration ; G4 Doze ; G5 gants | Non faits (non bloquants) : à observer lors de la première vraie sortie avec la version livrée |

**Conclusion** : le besoin est faisable tel quel sur le S25 et la Forerunner 265S. Aucune adaptation des libellés. Le développement (126-c à 126-f) peut partir.

## Développement — 126-c, 126-d, 126-e (developpeur, 27/12/2026)
Branche `feature/126-rappel-depart`, un commit par lot. Sources : décision du porteur du 27/12 (en tête), ADR 015 (acceptée), maquette 126.

**126-c — domaine et données**
- `domain/PlannedSessionReadiness` : lecture de préparation (`readiness`) et prédicat « prête » (`isReady`) **extraits** de `HomeViewModel.withDetails` et `PlannedSessionStart.canStart`, qui les appellent (règle de l'accueil inchangée, tests du 040 verts sans modification) ; `hasDepartureReminder` (D1 + D3 : séance simple, `Sport.remindersDuringEffort` ; ni natation, piscine ou eau libre, ni triathlon).
- `UserProfile.departureReminderEnabled` (**vrai** par défaut), `ProfilePreferences` (clé absente = vrai), `BackupProfile` (absent d'une ancienne sauvegarde = vrai, format 2 inchangé).
- `SessionDao.observeDepartureCandidates` / `getDepartureCandidates` (séances `PLANNED` à partir d'une heure, séance en cours, avec leurs détails), exposées par `SessionRepository`.

**126-d — rappel, actions, observateur**
- `reminders/DepartureCycle` (pur) : H, relances toutes les 5 min jusqu'à H+60 (jamais après la fin prévue : 8 relances pour 40 min), dernier rappel annoncé (« Dernier rappel · démarre depuis l'appli »), retrait 5 min après ; « Dans 5 min » relance 5 min après l'appui sans repousser la limite.
- `reminders/DepartureReminders` : `sync()` idempotente, **une seule alarme** (`ReminderScheduler.scheduleDeparture` : `RTC_WAKEUP` à l'heure prévue, relances en `ELAPSED_REALTIME_WAKEUP`, variante A et repli `setWindow`), mémoire `shared_prefs/departure_reminder.xml` exclue des sauvegardes ; `start` / `snooze` / `stop` ; `observe` (Room + réglage), lancé par `FuelApplication`.
- `reminders/DepartureNotifications` : canal « Départ » (haute importance, `VISIBILITY_PUBLIC`), titre « Départ prévu à 8:00 » puis « … · il y a 10 min », texte « Sortie longue · appuie sur Démarrer » (nom coupé à 18 caractères), 3 actions dans l'ordre avec icônes `ic_play`, `ic_snooze`, `ic_notifications_off`, `setAuthenticationRequired(false)`, balayage = `deleteIntent` ; confirmation « C'est parti » / « 1re prise à HH:MM » retirée après 2 min ; erreur « Séance non démarrée » / « Ouvre Kerozen pour voir pourquoi ». Textes dans `strings_departure.xml`.
- Récepteurs : `AlarmReceiver.ACTION_DEPARTURE`, `NotificationActionReceiver.ACTION_DEPARTURE_START | SNOOZE | STOP | DISMISSED` ; `BootReceiver` + `TIME_SET`, `TIMEZONE_CHANGED` (reprogramme aussi les prises) ; ouverture de l'appli (`MainActivity`) ; « Supprimer toutes mes données » (`stopAllAndRun` annule l'alarme, `clearAll` ensuite).
- « Démarrer » : vérifie que la séance est encore éligible (sinon erreur), puis `LiveSessionController.start` (échéancier calé sur l'appui ; double appui : un seul démarrage). Aucun autre chemin ne démarre une séance.

**126-e — réglage, autorisation, aide**
- Menu Réglages, groupe « Séances et rappels », entre « Rappels & batterie » et l'aide montre : ligne à interrupteur « Rappel de départ » / « Une notification à l'heure prévue pour démarrer. » (toute la ligne bascule, ≥ 56 dp). Couper : l'observateur retire alarme et notification ; rallumer : reprogrammées.
- Demande anticipée de `POST_NOTIFICATIONS` (Android 13+) juste après l'enregistrement des horaires d'une séance concernée (réglage actif, autorisation manquante), et au rallumage de l'interrupteur ; accordée : `sync()` immédiat ; refusée sur l'écran Horaires : « Sans notifications, pas de rappel de départ ni de prise. » avec « Régler » vers « Rappels & batterie ».
- « Rappels & batterie », notifications bloquées : « Bloquées : aucun rappel de prise ni de départ ».
- Aide montre (RAP-2 CA3) : section « Rappel de départ » (relayé sur la montre avec ses boutons ; « certains compteurs ne la reçoivent pas : démarre alors depuis la montre ou le téléphone », sans nommer de modèle, essai Edge 1030 du 27/12) ; canaux « Prises » et « Départ » à laisser actifs. Site : entrée « Le rappel de départ » dans `site/aide.html`.
- `docs/architecture.md` : § 5.1, § 8.3, § 9 « Rappel de départ » (renvoi ADR 015), historique 0.36.

**Choix et écarts (à relire en revue)**
1. Balayage à H+3 ⇒ relance à **H+8** (balayer = « Dans 5 min », décision du porteur).
2. « Dans 5 min » quand la relance tomberait après la limite (appui après H+55) : **plus aucune relance**, la notification part (pas de relance plus tôt que demandé). Après « Dans 5 min » à H+2, les relances suivent à H+7, H+12… et le dernier rappel tombe à H+57.
3. Démarrage annulé (BUG-155) **après un départ par la notification** : pas de nouveau rappel ce jour-là (CA3 du ticket, qui prime sur l'ADR § 3.3). Démarrage annulé après un départ **depuis l'appli avant l'heure** : la séance redevient prête et le rappel de l'heure prévue revient.
4. Séance enregistrée après son heure : aucun rappel (D1 point 3) ; mémorisé par la liste des séances « préparées » avant leur heure.
5. Vibration : réglée **par canal** depuis Android 8 ; le canal « Départ » a une seule vibration longue, donc le rappel et la confirmation vibrent pareil (« une vibration » de la maquette).
6. Plusieurs séances : un seul rappel à la fois (la plus proche), comme l'ADR ; la suivante prend le relais.
7. Interrupteur dans le menu Réglages (décision du porteur), pas dans « Rappels & batterie » (ADR). Icône de la ligne : la cloche de « Rappels & batterie » (pas de nouvelle icône dessinée).
8. Refus des notifications au **rallumage** de l'interrupteur : demande système seule, sans message (le menu montre déjà la pastille « Bloqués » de « Rappels & batterie »).
9. Tests Robolectric : l'observateur n'est pas lancé par `StrictFuelApplication` (un collecteur sans fin par test) ; il est testé à part (`DepartureWiringTest`, dont un test avec la vraie `FuelApplication`).
10. Test instrumenté sur émulateur (ADR § 8) non écrit : le chemin réel `PendingIntent` → récepteur → `start` est couvert sous Robolectric (`DepartureWiringTest`).
11. `site/aide.html` : publié sur Cloudflare Pages dès la fusion dans `develop`, donc avant la version qui contient le rappel ; au porteur de choisir le moment de la fusion.

**Comment tester**
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.reminders.Departure*' --tests 'app.fuel.domain.PlannedSessionReadinessTest' --tests 'app.fuel.feature.settings.*'` et `./gradlew :data:testDebugUnitTest --tests 'app.fuel.data.repository.DepartureCandidatesTest' --tests 'app.fuel.data.backup.BackupFormatTest' --tests 'app.fuel.data.prefs.ProfileRepositoryTest'`.
- Appareil (126-f, **non vérifié sur appareil**) : installer `app/build/outputs/apk/debug/app-debug.apk` ; créer une séance vélo dans 10 min avec ravito et horaires ; verrouiller ; à l'heure : notification « Départ prévu à HH:MM », 3 actions ; tester « Dans 5 min » (revient 5 min après), balayage, « Ne plus rappeler », « Démarrer » depuis la montre (séance en cours, « C'est parti · 1re prise à … ») ; couper l'interrupteur (notification et alarme retirées) ; changer l'heure du téléphone ; redémarrer le téléphone pendant les relances. Puis la vraie séance du lendemain (CA15).

**Essai 126-f fait** (voir la section « Essai sur appareil — 126-f » en fin de ticket).

## Revue + QA (qa, 27/12/2026)
Branche `qa/126-rappel-depart` (base `feature/126-rappel-depart` 32bf8ee6). Détail des cas : `docs/tests.md` § 150.

**Verdict : vert** pour le code (revue + QA), **sous réserve de l'essai 126-f sur appareil**, non fait : CA11 (version réelle sur la 265S et l'Edge), CA15 et D126-2 / D126-10 (captures S25 clair et sombre, nuit écran éteint) restent **non vérifiés sur appareil**. Aucun défaut bloquant ; un défaut mineur corrigé, les autres remarques sont mineures ou à trancher (ci-dessous).

**Suite Gradle** (`spotlessCheck :app:assembleDebug :app:compileReleaseKotlin :app:lintDebug :app:testDebugUnitTest`) : **verte**, app 2 905 tests (201 ignorés), 0 échec (2 894 avant la QA + 11 ajoutés). `:data:testDebugUnitTest` : 251 tests, 19 échecs (`IntervalsAccountOAuthTest` 12, `SecretStoreTest` 5, `SecretStoreQaTest` 2 : `javax.crypto.JarVerifier`, JCE du poste) ; **les mêmes 19 échouent sur `develop`** (7aa3b54f, worktree temporaire, `app.fuel.data.secrets.*` : 22 tests, 19 échecs), fichiers non touchés par le ticket ; les tests 126 de `data` sont verts (`DepartureCandidatesTest` 2, `BackupFormatTest` 21, `ProfileRepositoryTest` 13).

**Revue de code** :
- Alarme : `RTC_WAKEUP` exacte à l'heure prévue, relances `ELAPSED_REALTIME_WAKEUP`, repli `setWindow` sans l'autorisation, une seule alarme (`fuel://departure`). OK.
- `PendingIntent` : tous `FLAG_IMMUTABLE` ; actions et balayage distincts par séance, heure prévue et action (`fuel://departure/{id}/{heure}/{action}`) ; récepteurs `AlarmReceiver`, `NotificationActionReceiver` et `BootReceiver` **non exportés**. OK (test ajouté).
- Relances et fin : H, H+5 … H+60, retrait à H+65 ; séance de 40 min : H+40 ; « Dans 5 min » ne repousse pas la limite. OK.
- Concurrence : `sync`, `start`, `snooze`, `stop` sous le même `Mutex` ; `clearAll` sous le verrou du contrôleur seulement, sans conséquence (la mémoire réécrite ne vise que des séances effacées). « Démarrer » alors qu'une autre séance tourne : rien ne démarre, « Séance non démarrée ». Séance supprimée ou devenue « à recalculer » avec la notification affichée : l'observateur la retire ; un appui tardif échoue proprement. OK.
- Redémarrage, mise à jour, heure, fuseau, autorisation des alarmes, ouverture de l'appli, restauration : `sync()` partout ; fuseau lu à chaque appel (`SystemZoneClock`). OK.
- Réglage coupé : alarme et notification retirées, relance oubliée ; rallumé : reprogrammé. OK.
- Rien ne démarre tout seul : un seul appel `live.start` dans le code du rappel, depuis `ACTION_DEPARTURE_START`. OK.
- Aucun code du prototype 126-a dans le livrable (`FuelDeparture`, `DepartureTestActivity`, `departure_test` absents ; `app/src/debug` ne contient que des ressources). OK.
- ADR 015 respectée, hors écarts déclarés (avis ci-dessous).

**Défaut corrigé** (commit sur `qa/126-rappel-depart`) :
- **Q126-1 (mineur)** — `DepartureCycle.phaseAt` appliquait la tolérance de 2 s d'une alarme exacte en avance à **tout** recalcul. Un recalcul sans alarme (ouverture de l'appli, écriture en base) dans les 2 s avant 8:00 affichait la notification **sans son** (groupe « silent ») et déplaçait l'alarme à 8:05 : le rappel de 8:00 ne sonnait pas. Même chose 2 s avant une relance : la relance était sautée. Sondé avant correction (recalcul à 7:59:59 ⇒ notification silencieuse affichée, alarme à H+5). Correction : la tolérance ne vaut qu'au tir de l'alarme (`DepartureReminders.syncLocked`, paramètre `tolerance` de `phaseAt` / `nextAlertAfter`). Tests : `DepartureQaTest` « a recalculation one second before… » (× 2) et « an exact alarm a little early still rings once ».

**Remarques mineures, non corrigées (aucune ne bloque)** :
- **Q126-2 (corrigée le 27/12, voir « Correctif Q126-2 et site ») — deux séances à moins de 65 min d'écart** (CA4 « chaque séance a son propre rappel ») : tant que la 1re est dans sa fenêtre, la 2e n'a pas d'alarme. Sondé : séances à 8:00 et 8:30, aucun appui ⇒ la 2e notification arrive à 9:05 (« Départ prévu à 8:30 · il y a 35 min »). Fichier : `DepartureReminders.kt`, `syncLocked`, `minByOrNull { it.key.plannedStartAt }`. Proposition : retenir la séance dont l'heure prévue est la plus **récente** parmi celles déjà passées (sinon la prochaine à venir). Cas rare (double séance rapprochée, la 1re ignorée) : **à trancher par l'architecte**, ticket de suite possible.
- **Q126-3 — démarrage depuis l'appli après l'heure, puis annulé** (BUG-155) : la notification revient (sans son, puis relances). CA3 ne l'interdit que pour un départ par la notification. « L'athlète a déjà agi » vaut aussi ici. **Question au PO** ; défaut proposé : laisser tel quel (le rappel aide celui qui a annulé par erreur).
- **Q126-4 — séance après 23:00** : à minuit, `isReady` (date ≥ aujourd'hui, ticket 040) la rend non éligible : relances arrêtées et « Démarrer » répond « Séance non démarrée ». Cohérent avec ▶ de l'accueil ; accepté.
- **Q126-5** — « Démarrer » d'une notification périmée (séance déplacée entre-temps, relais montre en retard) démarre quand même la séance : appui volontaire, accepté. Un 2e appui sur « Démarrer » republie « C'est parti » (2e vibration) : accepté.
- **Q126-6 — confirmation « C'est parti »** : canal « Départ » ⇒ son **et** vibration sur le téléphone (la maquette dit « une vibration »). À regarder pendant 126-f ; sinon accepté (écart 5).
- **Q126-7** — la republication silencieuse (`setSilent` après un redémarrage) range la notification dans le groupe « silent » de `NotificationCompat` ; sans effet visible avec une seule notification. À regarder sur la montre pendant 126-f.

**Avis sur les écarts déclarés par le développeur** :
1. Balayage à H+3 ⇒ H+8 : **acceptable** (CA7 bis laisse le choix ; balayer = « Dans 5 min »).
2. « Dans 5 min » après H+55 ⇒ plus rien : **acceptable** (la limite n'est jamais repoussée). Nuance pour le PO : un appui à H+56 sur une notification qui n'annonçait pas encore « Dernier rappel » arrête tout sans l'avoir dit.
3. Démarrage annulé : conforme à CA3, qui prime sur l'ADR § 3.3. **Acceptable** ; voir Q126-3.
4. Séance enregistrée après son heure : conforme à D1 point 3. **Acceptable.**
5. Vibration par canal : contrainte Android 8+. **Acceptable** ; voir Q126-6.
6. Un seul rappel à la fois, la plus proche : conforme à l'ADR, mais ne tient pas CA4 quand deux séances se chevauchent. **Acceptable pour cette version**, voir Q126-2.
7. Interrupteur dans le menu Réglages : décision du porteur. **Conforme.**
8. Refus au rallumage sans message : **acceptable** (pastille « Bloqués » visible).
9. Observateur hors `StrictFuelApplication` : **acceptable**, couvert par `DepartureWiringTest` (dont la vraie `FuelApplication`).
10. Pas de test instrumenté : **acceptable** ; le chemin `PendingIntent` → récepteur → `start` est couvert sous Robolectric ; le service réel reste à l'essai 126-f.
11. `site/aide.html` publié dès la fusion dans `develop` : **décision du porteur** (proposition : fusionner quand même, l'entrée n'annonce rien de faux sinon qu'elle précède la version).

**Critères** : CA1 à CA10, CA12 à CA14 et D126-1, D126-3 à D126-9 vérifiés par les tests (dont 11 ajoutés : restauration d'une sauvegarde, notifications coupées dans Android, `PendingIntent`, séance de 40 min, action périmée, balayage après la fin, erreur sans son qui ouvre l'appli, Q126-1). Textes conformes à la maquette § 3 (tutoiement, `5 min` et `1 h` en espace insécable comme le reste de l'appli, ≤ 40 caractères en 24 h et 12 h). **Non vérifiés sur appareil** : CA11, CA15, D126-2 (capture sans ellipse), D126-10.


## Essai sur appareil — 126-f (porteur, 27/12/2026, version réelle debug, S25 + Forerunner 265S)
Journal système relu par le chef de projet.

| Scénario | Résultat |
|---|---|
| Interrupteur « Rappel de départ » dans Réglages › Séances et rappels, actif par défaut | ✅ |
| Séance vélo prête créée pour dans quelques minutes : notification à l'heure prévue (20:15:00), 3 actions sur le S25 et la 265S | ✅ |
| Relance 5 min après (20:20:05) | ✅ |
| « Démarrer » depuis la 265S, téléphone verrouillé | ✅ action reçue, service de premier plan autorisé par Android (`Background started FGS: Allowed`), séance démarrée, confirmation « C'est parti · 1re prise à … » vue sur la montre et le téléphone ; son jugé acceptable par le porteur (Q126-6 close) |
| 2e séance : « Ne plus rappeler » à la 1re notification (20:25:05) | ✅ plus aucune relance, séance non démarrée, toujours prévue |
| Edge 1030 | ❌ rien reçu (voir 126-a) : limite écrite dans l'aide, sans nommer de modèle |

Non observés (non bloquants) : relance pendant une activité Garmin déjà lancée, Doze profond, gants. Suivi proposé hors ticket : Q126-2 (deux séances à moins de 65 min d'écart).

## Correctif Q126-2 et site (developpeur, 27/12/2026, demande du porteur avant la sortie)
**Q126-2 corrigée** (`DepartureReminders.syncLocked`) : parmi les rappels actifs, la séance dont l'heure prévue, déjà passée, est la plus récente ; sinon la prochaine à venir. Règle ajoutée à l'ADR 015 § 3.2.
- 8:00 et 8:30 sans appui : rappel de 8:00 de 8:00 à 8:25, à 8:30 la notification (même id) passe à « Départ prévu à 8:30 », une seule sonnerie, relances 8:35 … 9:30, retrait à 9:35. Plus rien pour 8:00 après la bascule.
- Le rappel remplacé entre dans la mémoire « arrêtées » (et son « Dans 5 min » éventuel est effacé) : il ne revient pas si la 2e est arrêtée, démarrée ou déplacée ensuite.
- L'unique alarme vise la plus proche de : prochaine relance du rappel affiché (ou « Dans 5 min »), heure prévue de la séance suivante (RTC). Ex. 8:00 repoussée à 8:32 à 8:27 ⇒ alarme à 8:30 pour la 2e.
- Séance en cours (comportement de l'ADR 015 § 3.2, **inchangé**) : 8:00 démarrée et toujours en cours à 8:30 ⇒ aucune notification de départ ; à sa fin (ex. 8:40), le rappel de 8:30, encore dans sa fenêtre, revient **sans son** et ses relances reprennent (8:45). 8:00 démarrée puis terminée avant 8:30 ⇒ rappel de 8:30 à 8:30 avec son.

Tests ajoutés (`DepartureRemindersTest`, horloge simulée, 7) : sans appui (suite complète des sonneries), titre et son à 8:30, 8:00 « Ne plus rappeler », 8:00 « Dans 5 min » vers 8:32, la 1re ne revient pas après arrêt de la 2e, 8:00 démarrée et finie avant 8:30, 8:00 encore en cours à 8:30.

**Site** : point « Rappel de départ » ajouté au bloc « Pendant » de l'accueil (`site/index.html`) ; section de l'aide relue.

**Comment tester** : `./gradlew :app:testDebugUnitTest --tests 'app.fuel.reminders.*'`. Sur appareil (facultatif) : deux séances vélo prêtes à 30 min d'écart, ne rien toucher : la notification passe à la 2e séance à son heure. **Non vérifié sur appareil.**

## Revue + QA du correctif Q126-2 et du site (qa, 27/12/2026)
Branche `qa/126-rappel-depart`, commits relus `b0d1a65e` (correctif) et `50d4cd42` (site). Détail : `docs/tests.md` § 150, Q-126-16 à Q-126-20.

**Verdict : vert.** Aucun défaut.

**Correctif** (`DepartureReminders.syncLocked`) : règle conforme à l'ADR 015 § 3.2 (la plus récente déjà à l'heure, sinon la prochaine). Revu :
- CA sans régression : relances, fin à 1 h (retrait H+65), « Dans 5 min », « Ne plus rappeler », séance en cours prioritaire, déplacement, suppression : les 37 tests de `DepartureRemindersTest` et ceux de `DepartureQaTest` sont verts.
- Pas de double sonnerie : une seule alarme (même `PendingIntent`), le minimum de la prochaine relance et de l'heure de la séance suivante ; si la relance de la 1re tombe pile à l'heure de la 2e (8:30), seule la 2e sonne.
- Pas de séance qui revient après arrêt : la séance remplacée entre dans « arrêtées », son « Dans 5 min » est effacé.
- Mêmes heures et clocks : relance et heure suivante en heure murale, l'une en `ELAPSED`, l'autre en `RTC` ; comparaison juste.
- Remarque (pas un défaut, déjà le cas avant) : un recalcul sans alarme (ouverture de l'appli) entre 8:30:00 et l'arrivée de l'alarme de 8:30 affiche la 2e sans son et pose la relance à 8:35, comme pour une séance seule.

Tests ajoutés par la QA (3, `DepartureRemindersTest`) : 2e séance hors de la grille des 5 min (8:00 et 8:32 : 8:30 pour la 1re, 8:32 pour la 2e, jamais deux) ; bascule en chaîne 8:00, 8:30, 8:31 puis 8:31 supprimée (rien ne revient) et 8:30 déplacée à 9:00 (nouveau rappel) ; deux séances à la même heure (une seule notification, l'arrêt ne fait rien revenir).

**Site** : HTML équilibré (`index.html`, `aide.html`), symbole `#i-bell` présent et dans le style du sprite (trait 2, bouts arrondis, `currentColor`), badge `aria-hidden`, couleurs et classes inchangées (contrastes inchangés). Textes : tutoiement, `&nbsp;` avant `: ; » ` et après `«`, aucun chiffre de dose (seulement `5 min` et `1 h`). Exact par rapport au livré (« Démarrer » sans ouvrir l'appli, « Dans 5 min » 5 min plus tard, toutes les 5 min pendant 1 h, pas de natation ni de triathlon dans l'aide). Aucune mention des séances rapprochées (consigne du porteur du 27/12). Captures 360 et 1280 px relues : point en tête, 5e point seul sur sa ligne à 1280 px, rien ne déborde.

**Suite Gradle** (`spotlessCheck :app:assembleDebug :app:compileReleaseKotlin :app:lintDebug :app:testDebugUnitTest`) : **verte**, app 2 915 tests (201 ignorés), 0 échec (2 905 + 7 du développeur + 3 de la QA).

**Non vérifié sur appareil** : la bascule entre deux séances rapprochées (S25, 265S).
