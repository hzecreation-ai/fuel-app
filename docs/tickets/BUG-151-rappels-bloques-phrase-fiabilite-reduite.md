# BUG-151 — Rappels & batterie : pastille « Bloqués » mais phrase « Fiabilité réduite »

- **Statut** : à décider (PO : texte)
- **Gravité** : mineure (cohérence du message)
- **Lié à** : 078 CA4, 015
- **Trouvé par** : revue + QA du 078 (02/12/2026)

## Étapes
1. Refuser les notifications de l'appli dans le système.
2. Réglages : la ligne « Rappels & batterie » montre la pastille corail « Bloqués ».
3. Ouvrir « Rappels & batterie ».

## Attendu
L'en-tête dit la même chose que la pastille : aucun rappel ne s'affichera tant que les notifications sont bloquées.

## Obtenu
En-tête : pastille corail « Bloqués » puis la phrase « Fiabilité réduite : des rappels peuvent manquer ou arriver en retard. » (`reminders_status_degraded`, choisie par `diagnostics.degraded`, alors que la pastille suit `diagnostics.health`). Le message minimise la panne (aucun rappel, pas « des rappels peuvent manquer »). Dans le cas « alarmes refusées », la pastille « Fiabilité réduite » est suivie de la phrase « Fiabilité réduite : … » (redite, sans gravité).

## Piste
Une phrase par état de `ReminderHealth` (nouvelle chaîne pour `Blocked`, par ex. « Notifications bloquées : aucun rappel ne s'affichera. ») ; la phrase « degraded » pour `Reduced` peut perdre son préfixe redondant. Le 078 avait pour consigne « textes inchangés » (CA5) : décision du PO avant de toucher au texte.
