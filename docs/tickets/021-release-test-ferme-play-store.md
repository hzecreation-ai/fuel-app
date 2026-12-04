# Ticket 021 — Build signé et test fermé Play Store

- **Statut** : à faire — actions de compte réservées au porteur
- **Taille** : M
- **Dépendances** : 020 ; nom de l'appli et package définitifs (D4 : « Kerozen », `com.hze.kerozen`, porteur 04/12/2026)
- **Réf.** : architecture §10 et §12 ; ENF-4, ENF-12, H3, Q3

## User stories couvertes
Livraison du MVP (Q3 : test fermé puis public).

## Critères d'acceptation
- [ ] Workflow `release.yml` (déclenchement manuel) produisant un AAB signé avec la clé d'upload fournie par le porteur via les secrets GitHub ; Play App Signing activé.
- [ ] `docs/deploiement.md` (agent devops) : procédure de build, signature et dépôt.
- [ ] Politique de confidentialité publiée (données locales ; seuls appels sortants : Open-Meteo et Intervals.icu ; suppression).
- [ ] Play Console renseignée par le porteur : Sécurité des données, déclaration du type de service de premier plan + vidéo, alarmes exactes, classification du contenu, public adulte.
- [ ] Piste **test fermé** ouverte ; si l'accès production est visé, ≥ 12 testeurs inscrits 14 jours consécutifs (règle des comptes développeur personnels récents).
- [ ] Aucune publication ni push sans accord explicite du porteur.


## Note du ticket 011 (25/11/2026, revue R4)
Politique de confidentialité et section « Sécurité des données » du Play Store :
- **Position approximative** : lue une seule fois au moment de « Récupérer la météo », après une explication et l'accord de l'utilisateur (`ACCESS_COARSE_LOCATION` seulement).
- Elle est **envoyée arrondie (~1 km) à Open-Meteo** (tiers, Suisse) pour la prévision, avec l'adresse IP inhérente à tout appel réseau, **puis oubliée** : jamais enregistrée, journalisée ni exportée.
- Seules la température, l'humidité et leur source sont gardées dans la séance.
- Play Console, « Sécurité des données » : position approximative « collectée » (transmise hors de l'appareil), éphémère (non stockée), facultative, pour une fonctionnalité de l'appli (météo), non partagée à des fins publicitaires.

### Note héritée (porteur, 28/11/2026)
- Logo Intervals.icu : utilisé dans l'appli pour l'usage personnel (ticket 022). **Avant toute publication**, vérifier ses conditions d'utilisation (marque) et le remplacer par un pictogramme original + texte si nécessaire.
