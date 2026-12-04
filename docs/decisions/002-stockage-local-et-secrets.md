# ADR 002 — Stockage local, secrets, export et sauvegarde

- **Statut** : proposé (24/11/2026, mis à jour le 25/11/2026 : seul secret = clé Intervals.icu)
- **Besoins** : ENF-2, ENF-3, ENF-4, ENF-5, HIS-5, RAV-1 CA3, PRO-3 CA2, R10.

## Contexte
Pas de compte ni de serveur (Q1). Données sensibles (poids, ressenti digestif, historique des séances). Un seul secret à protéger : la clé API personnelle Intervals.icu. Historique à conserver lors d'un changement de téléphone.

## Options
- Données métier : Room / SQLDelight / fichiers JSON.
- Réglages : DataStore / SharedPreferences.
- Secrets : `EncryptedSharedPreferences` (bibliothèque `androidx.security:security-crypto`, **dépréciée**) / Android Keystore + Tink / Keystore « à la main ».
- Chiffrement de la base : SQLCipher / chiffrement de l'appareil (FBE, natif Android 9+ sur les appareils récents).
- Sauvegarde : export manuel seul / sauvegarde Android automatique / les deux.

## Décision
- **Room** pour produits, modèles, séances, prises et ressentis ; **instantanés** (produit, paramètres du moteur, résultats) stockés dans la séance pour la lisibilité après suppression et la reproductibilité.
- **DataStore** pour le profil et les réglages.
- **Coffre à secrets** = DataStore dédié dont les valeurs sont chiffrées par **Tink AEAD (AES-256-GCM)**, clé maîtresse protégée par l'**Android Keystore**. Interface `SecretStore` (get/put/putAll/clear) dans `:data`. **Contenu (ADR 008, ticket 054)** : la connexion Intervals.icu (mode, jeton OAuth, athlète, nom, portée), la tentative de connexion en attente (`state`, vérificateur PKCE, heure ; effacée au retour) et, en debug seulement, la clé API personnelle. `putAll` écrit plusieurs valeurs en une seule transaction DataStore (pas de connexion à moitié enregistrée).
- Pas de SQLCipher au MVP : la base est dans le stockage privé de l'appli, chiffré par l'appareil ; on évite une dépendance native et un coût de perf. À réévaluer si diffusion publique.
- **Export/import JSON** versionné via le Storage Access Framework (aucune permission), sans la connexion Intervals.icu (jeton ou clé).
- **Sauvegarde Android automatique activée** pour la base et le profil, **exclue** pour le coffre (règles `dataExtractionRules` + `fullBackupContent` pour Android 9–11).
- « Supprimer toutes mes données » efface les trois stockages (base, profil, coffre) et annule les alarmes.

## Conséquences
- + Simple, hors-ligne, standard ; secrets non exportables et non sauvegardés (l'utilisateur reconnecte son compte Intervals.icu sur un nouveau téléphone — acceptable et plus sûr).
- + Migrations Room testées dès la première évolution de schéma (`exportSchema = true`).
- − La base n'est pas chiffrée par l'appli elle-même (dépend du chiffrement de l'appareil).
- − La sauvegarde Google dépend du compte Google de l'utilisateur (déclarée dans « Sécurité des données »).
