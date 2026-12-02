# Ticket 090 — Tests : attente commune et horloge fixe

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : S à M
- **Priorité** : 2

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §3 « Tests » et recommandation 7.
32 fichiers de test ont leur propre `waitFor` / `awaitUntil`, dont au moins 10 en boucle avec `Thread.sleep(10)` (délai max ~5 s) : lenteur et instabilité en CI. 14 fichiers lisent l'horloge réelle (`System.currentTimeMillis`, `LocalDate.now()`, `Instant.now()`) alors que l'appli injecte une `Clock` : risque d'échec vers minuit ou au changement d'heure (cf. BUG-079).

## Critères d'acceptation
- [ ] CA1 : une aide de test commune (ou des exécuteurs Room synchrones avec le dispatcher de test) ; plus aucune copie locale de `waitFor`.
- [ ] CA2 : plus de `Thread.sleep` pour attendre un état dans les tests unitaires.
- [ ] CA3 : les 14 tests utilisent une horloge fixe ; un garde-fou signale `now()` sans horloge dans les tests (liste d'exceptions justifiée).
- [ ] CA4 : durée de la suite complète mesurée avant / après dans la fiche ; aucun test retiré.
