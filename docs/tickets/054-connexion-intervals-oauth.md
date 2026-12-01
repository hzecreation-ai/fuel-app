# Ticket 054 — Connexion à Intervals.icu gérée par l'appli (remplacer la saisie de la clé API)

- **Statut** : à faire plus tard — note du porteur (01/12/2026), à planifier
- **Taille** : M
- **Dépendances** : 018 (coffre des secrets et Intervals.icu), 022 et 036 (séances Intervals.icu), 048 et 053 (écritures éventuelles sur le compte), 021 (publication)

## Besoin (porteur)
Aujourd'hui, l'athlète doit copier sa **clé API** Intervals.icu dans l'appli. Le porteur veut la remplacer par une **connexion à Intervals.icu gérée par l'appli** : un bouton « Se connecter à Intervals.icu », la page de connexion d'Intervals.icu, puis le retour dans l'appli, sans clé à recopier.

## À instruire avant de planifier
1. **Mécanisme proposé par Intervals.icu** : vérifier qu'Intervals.icu propose une connexion OAuth pour les applis tierces, comment enregistrer l'appli (identifiant client, adresse de retour), quels **droits** (lecture du calendrier ; écriture pour les tickets 048 et 053) et quelle durée de vie du jeton.
2. **Sécurité sur Android** :
   - connexion dans un Custom Tab du navigateur, jamais dans une WebView qui verrait le mot de passe ;
   - PKCE ;
   - adresse de retour par App Link vérifié ;
   - jeton rangé dans le coffre du 018 (Keystore) ;
   - aucun secret client dans le code de l'appli.
3. **Cycle de vie** : renouvellement du jeton, déconnexion (révocation), jeton expiré ou révoqué, suppression totale des données (017).
4. **Migration** : les utilisateurs qui ont déjà une clé API la gardent, ou sont invités à se reconnecter ; on garde la clé API en mode « avancé » ou on la retire.
5. **Comptes et publication** : l'enregistrement de l'appli auprès d'Intervals.icu est fait **par le porteur** (comptes et secrets gérés par lui uniquement, CLAUDE.md). Politique de confidentialité (021) à mettre à jour.

## Critères d'acceptation (à préciser)
- [ ] Étude du mécanisme d'Intervals.icu documentée (fiche ou ADR).
- [ ] « Se connecter à Intervals.icu » sans saisie de clé ; jeton dans le coffre ; déconnexion qui révoque.
- [ ] Parcours actuels (022, 036, pré-calcul 025) inchangés une fois connecté.
