# Ticket 042 — Ressenti : digestion illustrée par les mêmes émoticônes que l'effort et la forme

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : S
- **Dépendances** : 034 (ressenti en 3 questions)

## Besoin (porteur)
Sur la page de ressenti, les icônes de la question **digestion** (estomac avec des ondes) sont remplacées par **les mêmes émoticônes (visages)** que celles des questions effort et forme, pour une page homogène.

## Critères d'acceptation
- [ ] CA1 : les 4 niveaux de digestion (« Rien à signaler », « Gêne légère », « Gêne marquée », « J'ai dû ralentir ou m'arrêter ») utilisent des visages du même style que l'effort et la forme : trait, tête « galet », vert sapin. L'expression va de serein à mal en point, sans rouge ni visage alarmant. On réutilise les dessins existants de la forme (`ic_feeling_form_*`) quand l'expression convient ; sinon on crée un visage dans le même style.
- [ ] CA2 : même rendu dans la fiche de séance et la liste de l'historique (016/034). Les anciens ressentis (« ancienne échelle ») restent sans émoticône.
- [ ] CA3 : les dessins d'estomac (`ic_feeling_digestion_*`) devenus inutiles sont supprimés.
- [ ] CA4 : libellés, cibles, disposition adaptative (BUG-050) et tests inchangés ou adaptés ; captures `docs/captures/042-*.png` en clair et en sombre.
