# WC et Eau : guide pas à pas

Application Android communautaire pour trouver des **toilettes publiques** et des **points d'eau**, reliée au GPS du téléphone.

- **Carte** OpenStreetMap, centrée sur ta position GPS
- **Base de départ** : toilettes et points d'eau d'OpenStreetMap, chargés automatiquement autour de toi (monde entier) et gardés en cache sur le téléphone
- **Communauté** : après inscription (e-mail + mot de passe), chacun peut ajouter un WC ou un point d'eau, et signaler un point disparu
- **Itinéraire** : un bouton ouvre ton application de cartes habituelle
- Liste des points les plus proches, filtres Toilettes / Eau

Il y a 3 parties : **1** obtenir l'APK, **2** l'installer, **3** activer la partie communautaire (tu peux faire 1 et 2 d'abord, et la 3 ensuite).

---

## Partie 1 : obtenir le fichier APK (une seule fois, ~15 min, gratuit)

L'APK est compilé automatiquement par GitHub, tu n'as rien à installer sur ton PC.

1. Crée un compte gratuit sur **github.com** (Sign up), puis connecte-toi.
2. Clique sur **+** (en haut à droite) puis **New repository**.
   - Repository name : `wc-et-eau`
   - Choisis **Public** (les builds sont alors illimités et gratuits) ou Private (2000 min/mois gratuites, largement suffisant)
   - Clique **Create repository**.
3. Sur la page du dépôt vide, clique sur **uploading an existing file**.
4. Dézippe le dossier du projet sur ton PC. Ouvre-le et **sélectionne tout son contenu** (`app`, `.github`, `build.gradle`, `settings.gradle`, `gradle.properties`, `supabase.properties`, etc.), puis **glisse-dépose** le tout dans la page GitHub. Attends la fin du chargement.
   - Sur Windows, le dossier `.github` est visible. Sur Mac, affiche les fichiers cachés avec `Cmd + Maj + .`
5. En bas, clique **Commit changes**.
6. Vérifie que le dossier `.github` est bien dans le dépôt. Sinon : **Add file > Create new file**, nom `.github/workflows/build-apk.yml`, colle le contenu du fichier `build-apk.yml` du projet, puis **Commit**.
7. Clique sur l'onglet **Actions**. Une ligne « Compiler l'APK » s'exécute (rond orange). Après **5 à 10 minutes**, elle devient verte.
   - Si elle devient **rouge** : clique dessus, copie les dernières lignes d'erreur et envoie-les-moi, je corrige.
8. Retourne sur l'onglet **Code**. À droite, section **Releases** : clique sur la dernière (« WC et Eau - version 1 »), puis sur **WC-et-Eau.apk** pour le télécharger.

## Partie 2 : installer l'APK sur le téléphone

1. Ouvre la page **Releases** de ton dépôt GitHub **depuis le téléphone** (navigateur Chrome) et télécharge `WC-et-Eau.apk`. Ou télécharge-le sur le PC et envoie-le au téléphone (câble USB, Drive, e-mail).
2. Ouvre le fichier téléchargé (notification « Téléchargement terminé », ou application **Fichiers** > Téléchargements).
3. Android demande d'autoriser l'installation depuis cette source : touche **Paramètres**, active **Autoriser depuis cette source** (pour Chrome ou Fichiers), puis reviens en arrière.
4. Touche **Installer**. Si Google Play Protect affiche « Application non analysée » ou « Applications dangereuses bloquées », touche **Plus de détails** puis **Installer quand même** (normal : l'appli n'est pas publiée sur le Play Store).
5. Ouvre **WC et Eau**, accepte la **localisation** (« Précise », « Pendant l'utilisation de l'appli »). La carte se centre sur toi après quelques secondes (mieux en extérieur).

Utilisation :
- Zoome un peu : les pastilles 🚻 (marron) et 💧 (bleu) apparaissent. Un **anneau vert** = point ajouté par la communauté.
- Touche une pastille pour les détails (gratuit/payant, PMR, eau potable, horaires) et **Itinéraire**.
- Boutons à droite : **compte**, **liste des plus proches**, **ma position**, **+ ajouter**.

Pour mettre à jour l'appli plus tard : installe la nouvelle APK **par-dessus** l'ancienne, sans désinstaller (la clé de signature est fixe).

## Partie 3 : activer la partie communautaire (Supabase, gratuit)

Sans cette partie, l'appli affiche déjà toutes les données OpenStreetMap, mais les boutons compte et « + » expliquent que le serveur n'est pas branché.

1. Crée un compte gratuit sur **supabase.com**, puis **New project** (nom : `wc-et-eau`, choisis un mot de passe de base de données, région **Europe**, par ex. Paris ou Frankfurt). Attends 1 à 2 minutes.
2. Menu **SQL Editor** > **New query**. Ouvre le fichier `supabase_setup.sql` du projet, copie tout son contenu, colle-le, clique **Run**. Tu dois voir « Success ».
3. Menu **Authentication** > **Sign In / Providers** (ou *Providers*) > **Email** : tu peux **désactiver « Confirm email »** pour que l'inscription soit immédiate. Si tu le laisses activé, chaque nouvel utilisateur doit cliquer un lien reçu par mail avant de se connecter (plus sûr contre les faux comptes, mais l'envoi d'e-mails gratuit de Supabase est limité).
4. Menu **Project Settings** > **API** (ou *Data API*) : note deux valeurs
   - **Project URL** (ressemble à `https://abcdefgh.supabase.co`)
   - la clé **anon** / **publishable** (la longue clé publique, **pas** la clé `service_role`, qui est secrète)
5. Sur GitHub, ouvre le fichier `supabase.properties` du dépôt, clique sur le crayon (Edit) et complète :
   ```
   SUPABASE_URL=https://abcdefgh.supabase.co
   SUPABASE_KEY=ta_cle_anon_ou_publishable
   ```
   Puis **Commit changes**. GitHub recompile tout seul (onglet **Actions**, ~5-10 min).
6. Télécharge la nouvelle APK (Releases, la version la plus récente) et installe-la **par-dessus** l'ancienne.
7. Dans l'appli : bouton **compte** > saisis e-mail + mot de passe > **Créer un compte**. Puis bouton **+** : déplace la carte pour placer la croix sur le WC ou le point d'eau, **Valider l'emplacement**, remplis la fiche, **Publier**. Le point est visible par tous les utilisateurs.

La clé « anon/publishable » est faite pour être dans l'appli : la sécurité vient des règles du fichier SQL (tout le monde lit, seuls les membres connectés ajoutent, chacun ne modifie que ses propres points).

---

## Bon à savoir

- **Données OpenStreetMap** : © contributeurs OpenStreetMap (licence ODbL), mention affichée dans l'appli. Pour corriger ou compléter la base mondiale, on peut aussi contribuer sur openstreetmap.org.
- **Fond de carte** : les tuiles du serveur public d'OpenStreetMap conviennent pour un usage perso ou entre amis. Pour une diffusion large, il faudra un fournisseur de tuiles dédié.
- **Modération** : les signalements arrivent dans Supabase, menu **Table Editor** > `reports`. Tu peux supprimer un point dans `points`.
- **Hors connexion** : les points OpenStreetMap déjà consultés restent affichés sans réseau (le fond de carte aussi, en partie, via le cache).
- **Clé de signature** : le fichier `app/debug.keystore` est une clé de test, parfaite pour installer à la main. Pour publier sur le Play Store, il faudra une vraie clé privée.
- Idées pour la suite : confirmer/infirmer un point (votes), photos, notation propreté, import massif des données OpenStreetMap et data.gouv.fr dans Supabase, mode sombre, version iPhone.
