# Ticket 028 — Boissons en mL (pas de 250 mL) et hydratation en rythme continu

- **Statut** : à faire — décisions du porteur (28/11/2026), après avis du Product Owner
- **Taille** : M
- **Dépendances** : 006/BUG-030 (½ bidons), 007 (échéancier), 013 (composition), 014 (horaires), 015 (rappels)
- **Réf.** : RAV-2, RAV-4, RAP-1/RAP-2, HYD-1, R5

## Décisions validées
1. **Boissons en mL** : dans la composition, une boisson s'ajoute/retire par **pas de 250 mL** et s'affiche en volume (« 750 mL »), jamais « ×0,5 / ×1,5 ». Les autres produits sont inchangés.
2. **Hydratation en rythme continu** : l'eau n'est plus une « prise » ponctuelle sur les créneaux de 20 min. Affichage : « Boire ~X mL toutes les N min (2 à 4 gorgées) », N **réglable 10 / 15 / 20 min, 10 par défaut** ; repère « Bidon 1 (500 mL) fini vers 1:00 » (course à pied : « flasque finie vers… ») ; mention « la soif reste le guide ». Sortie < 60–75 min : pas de plan de boisson imposé (boire selon la soif).
3. **Rappels montre/Edge** (notifications relayées par Garmin Connect) : par défaut, rappel boisson **intégré aux rappels de prise** (« Gel + boire ») + rappel « **bidon à finir** » ; **option « gorgées » toutes les N min, désactivée par défaut** ; un rappel gorgées à ±3 min d'un rappel de prise est fusionné avec lui.
4. **Plafond d'eau inchangé** (1 200 mL/h, ≤ 0,8 × perte estimée, validé D1) ; le PO suggère ~800 mL/h hors chaleur : à faire relire par un diététicien / médecin du sport avant publication (R5/Q12).

## Critères d'acceptation
- [ ] CA1 : composition : +/− d'une boisson = 250 mL ; affichage en mL partout (lignes du plan, horaires) ; proposition automatique exprimée en mL.
- [ ] CA2 : horaires : la boisson sort des créneaux de prise ; piste « hydratation » séparée (débit, rythme N, repères bidon/flasque) ; les solides gardent leurs créneaux.
- [ ] CA3 : réglage du rythme (10/15/20, défaut 10) dans le profil et par séance ; le total horaire ne change pas.
- [ ] CA4 : textes de rappels : « Gel + boire », « Bidon 1 à finir » (≤ 40 caractères) ; option « gorgées » (désactivée par défaut) avec fusion ±3 min ; préparé pour le ticket 015 (qui envoie les notifications).
- [ ] CA5 : sortie courte (< 60–75 min) : pas de plan de boisson imposé, message « boire selon la soif ».
- [ ] Tests (conversion mL, découpage du rythme, fusion des rappels, sortie courte) ; aucun plafond de sécurité dépassé.
