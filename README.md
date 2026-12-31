# DataShare

Application web de **transfert de fichiers** : un utilisateur dépose un fichier et obtient un **lien de téléchargement unique**, valable de 1 à 7 jours, qu'il partage avec n'importe quel destinataire, sans que celui-ci ait besoin d'un compte. Le fichier peut être protégé par un mot de passe, et l'utilisateur retrouve ses envois dans son espace personnel.

Projet 3 du parcours **Expert DevOps** d'OpenClassrooms : *Piloter le développement d'une solution full-stack*.

## Sommaire
- [Fonctionnalités](#fonctionnalités)
- [Stack technique](#stack-technique)
- [Architecture](#architecture)
- [Prérequis](#prérequis)
- [Installation](#installation)
- [Configuration](#configuration)
- [Base de données](#base-de-données)
- [Lancer l'application](#lancer-lapplication)
- [API](#api)
- [Tests et qualité](#tests-et-qualité)
- [Accessibilité](#accessibilité)
- [Utilisation de l'IA](#utilisation-de-lia)
- [Choix et limites](#choix-et-limites)
- [Troubleshooting](#troubleshooting)

## Fonctionnalités

| US | Fonctionnalité | État |
|---|---|---|
| US01 | Upload avec compte : lien unique, expiration de 1 à 7 jours (7 par défaut), 1 Go maximum, extensions interdites | ✅ |
| US02 | Téléchargement via le lien, sans compte : nom, type, taille et expiration visibles avant téléchargement | ✅ |
| US03 | Création de compte : email unique, mot de passe de 8 caractères minimum, hashé (BCrypt) | ✅ |
| US04 | Connexion : email + mot de passe, token JWT | ✅ |
| US05 | Historique « Mon espace » : nom, taille, date d'envoi, expiration, état du lien, filtres | ✅ |
| US06 | Suppression d'un fichier par son propriétaire, avec confirmation | ✅ |
| US07 | Upload anonyme | ➖ optionnelle, non retenue |
| US08 | Gestion des tags | ➖ optionnelle, non retenue |
| US09 | Mot de passe sur un fichier (6 caractères minimum, hashé) | ✅ |
| US10 | Expiration automatique : purge quotidienne du fichier et de ses données | ✅ |

## Stack technique

| Partie | Technologies |
|---|---|
| Back | Java 21, Spring Boot 4.2.1 (Web MVC, Security, Data JPA, Validation), JJWT 0.13.0, MapStruct 1.6.3, Lombok |
| Base de données | PostgreSQL 17, démarrée par Docker Compose |
| Stockage des fichiers | disque local (dossier `backend/storage/`) |
| Front | Angular 22.3 (composants standalone, signaux) |
| Tests | JUnit 5, Mockito, MockMvc, Testcontainers, JaCoCo, Vitest, Cypress 16.7 |
| Qualité | Trivy 0.77.0, `npm audit`, k6 2.4.0, Lighthouse |

## Architecture

```
datashare/
├── backend/                 API REST Spring Boot (port 8080)
│   ├── compose.yaml         base PostgreSQL (Docker Compose)
│   ├── db/init/             schéma SQL exécuté à la création de la base
│   ├── .env.example         modèle des variables d'environnement
│   └── src/main/java/com/openclassrooms/datashare/
│       ├── controller/      entrées HTTP (auth, fichiers, téléchargement)
│       ├── service/         logique métier, stockage, purge planifiée
│       ├── repository/      accès aux données (Spring Data JPA)
│       ├── entity/          User, SharedFile
│       ├── dto/ mapper/     objets échangés et conversion (MapStruct)
│       ├── security/        Spring Security, filtre et service JWT
│       ├── exception/       erreurs métier et traduction en codes HTTP
│       └── config/          propriétés d'upload
├── frontend/                application Angular (port 4200)
│   ├── src/app/core/        modèles, services HTTP, intercepteur, guard, utilitaires
│   ├── src/app/pages/       login, register, upload, download, my-space
│   └── cypress/             tests end-to-end
├── scripts/                 scripts d'installation (Windows et Mac/Linux)
├── perf/k6/                 scénario de test de charge
└── docs/                    architecture, API, IA, captures des tests, de la sécurité et de la performance
```

**Parcours d'une requête authentifiée :** le guard Angular vérifie la session, l'intercepteur ajoute `Authorization: Bearer <token>`, le filtre JWT de Spring vérifie le token, puis la requête passe par controller → service → repository → PostgreSQL, et par le stockage disque pour les fichiers.

| Vue globale | Couches front et back | Modèle de données (MCD) |
|---|---|---|
| ![Vue globale](docs/architecture/architecture-globale.png) | ![Couches](docs/architecture/architecture-couches.png) | ![MCD](docs/architecture/mcd.png) |

Sources modifiables : `docs/architecture/architecture.drawio` et `docs/architecture/mcd.drawio`.

## Prérequis

| Outil | Version | Rôle |
|---|---|---|
| JDK | 21 | compiler et lancer l'API |
| Maven | — | inutile à installer : le Maven Wrapper (`mvnw`) du projet le télécharge |
| Node.js / npm | 22 / 10.9 | front Angular |
| Docker Desktop | récent, **démarré** | base PostgreSQL et tests d'intégration |
| Git | — | cloner le dépôt |

Ports utilisés : **5432** (PostgreSQL), **8080** (API) et **4200** (front). Ils doivent être libres.

## Installation

```powershell
git clone https://github.com/Vboxmoh/datashare.git
cd datashare
```

### Installation automatique (recommandée)

Docker Desktop doit être démarré.

```powershell
# Windows
powershell -ExecutionPolicy Bypass -File .\scripts\install.ps1
```
```bash
# Mac / Linux
./scripts/install.sh
```

Le script :
1. crée `backend/.env` à partir de `backend/.env.example`, avec un secret JWT et un mot de passe de base **générés aléatoirement** (un `.env` existant n'est jamais écrasé) ;
2. démarre PostgreSQL avec Docker Compose et attend qu'il soit prêt : au premier démarrage, le schéma `backend/db/init/01-schema.sql` est créé ;
3. télécharge les dépendances du back (Maven) ;
4. installe les dépendances du front, aux versions exactes du `package-lock.json` (`npm ci`).

### Installation manuelle

1. **Configuration** : copier le modèle, puis remplacer les valeurs `change_me` et `JWT_SECRET` (voir [Configuration](#configuration)).
   ```powershell
   cd backend
   Copy-Item .env.example .env
   ```
   Générer un secret JWT aléatoire de 32 octets :
   ```powershell
   $b = New-Object byte[] 32; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
   ```
   (Mac/Linux : `openssl rand -base64 32`.)
2. **Base de données** : `docker compose up -d` dans `backend` (facultatif : l'API la démarre aussi d'elle-même, voir [Base de données](#base-de-données)).
3. **Front** : `npm ci` dans `frontend`.

## Configuration

Toutes les valeurs sont dans `backend/.env`, **jamais versionné** (voir `.gitignore`). Le modèle `backend/.env.example` liste les variables :

| Variable | Rôle | Valeur d'exemple |
|---|---|---|
| `POSTGRES_DB` | nom de la base | `datashare` |
| `POSTGRES_USER` | utilisateur de la base | `datashare` |
| `POSTGRES_PASSWORD` | mot de passe de la base | à générer |
| `JWT_SECRET` | clé de signature des tokens, en Base64, **au moins 32 octets** | à générer |
| `JWT_EXPIRATION_MS` | durée de validité d'un token | `3600000` (1 h) |
| `STORAGE_PATH` | dossier de stockage des fichiers | `./storage` |
| `FRONTEND_URL` | adresse du front, utilisée pour construire les liens de téléchargement | `http://localhost:4200` |
| `PURGE_CRON` | horaire de la purge des fichiers expirés (cron Spring à 6 champs) | `0 0 3 * * *` (3 h, heure de Paris) |

L'API lit `.env` dans le dossier où elle est lancée : elle doit donc être démarrée **depuis `backend`**.

## Base de données

- **Démarrage** : `backend/compose.yaml` décrit un conteneur `postgres:17-alpine`. Au lancement de l'API, `spring-boot-docker-compose` le démarre automatiquement s'il ne tourne pas (`lifecycle-management: start-only` : il n'est pas arrêté quand l'API s'arrête).
- **Schéma** : `backend/db/init/01-schema.sql` crée les tables `users` et `files`, leurs contraintes (email unique, taille de 1 Go maximum, expiration postérieure à la création) et leurs index. PostgreSQL l'exécute **uniquement à la création du volume**.
- **Validation** : Hibernate est configuré en `ddl-auto: validate` : il ne modifie jamais la base, et refuse de démarrer si les entités ne correspondent pas au schéma.
- **Données** : conservées dans le volume Docker `postgres-data` entre deux redémarrages.

| Action | Commande (dans `backend`) |
|---|---|
| Démarrer la base seule | `docker compose up -d` |
| Arrêter la base | `docker compose down` |
| Réinitialiser la base (supprime toutes les données, réapplique le schéma) | `docker compose down -v` |
| Ouvrir une console SQL | `docker compose exec postgres psql -U datashare -d datashare` |

## Lancer l'application

```powershell
# Terminal 1 : API (et base si elle n'est pas démarrée) – http://localhost:8080
cd backend
.\mvnw.cmd spring-boot:run          # Mac/Linux : ./mvnw spring-boot:run

# Terminal 2 : front – http://localhost:4200
cd frontend
npx ng serve
```

Premiers pas : créer un compte sur http://localhost:4200/register, déposer un fichier, puis ouvrir le lien obtenu dans une fenêtre de navigation privée pour le télécharger comme un destinataire.

| Page | Adresse | Accès |
|---|---|---|
| Dépôt d'un fichier | `/` | connecté |
| Connexion / Inscription | `/login`, `/register` | tous |
| Mon espace | `/my-space` | connecté |
| Téléchargement | `/download/{token}` | tous, avec le lien |

## API

| Méthode | Route | Authentification | Réponse |
|---|---|---|---|
| `POST` | `/api/auth/register` | non | 201 · 400 données invalides · 409 email déjà utilisé |
| `POST` | `/api/auth/login` | non | 200 `{ token, expiresIn }` · 400 · 401 identifiants incorrects |
| `POST` | `/api/files` | Bearer JWT | 201 fichier déposé (multipart : `file`, `expirationDays`, `password`) · 400 · 401 · 413 |
| `GET` | `/api/files` | Bearer JWT | 200 historique de l'utilisateur |
| `DELETE` | `/api/files/{id}` | Bearer JWT | 204 · 401 · 404 (fichier inexistant ou appartenant à un autre utilisateur) |
| `GET` | `/api/download/{token}` | non | 200 nom, type, taille, expiration, protégé ou non · 404 · 410 expiré |
| `POST` | `/api/download/{token}` | non | 200 contenu du fichier (`{ password }` si protégé) · 401 mot de passe incorrect · 404 · 410 |

Contrat complet : [`docs/api/openapi.yaml`](docs/api/openapi.yaml) (OpenAPI 3).

## Tests et qualité

| Document | Contenu |
|---|---|
| [`TESTING.md`](TESTING.md) | plan de tests : 60 tests back (unitaires + intégration), 3 scénarios E2E Cypress, critères d'acceptation, **couverture back de 94 %** (objectif 70 %) |
| [`SECURITY.md`](SECURITY.md) | scans `npm audit` et Trivy, analyse des résultats et décisions de sécurité |
| [`PERF.md`](PERF.md) | test de charge k6 (p95 de 126 ms), budget du front, Lighthouse (100 / 100 / 100) |
| [`MAINTENANCE.md`](MAINTENANCE.md) | procédures de mise à jour des dépendances, fréquences et risques |

Commandes principales :
```powershell
cd backend ; .\mvnw.cmd clean test       # tests back + rapport JaCoCo (Docker requis)
cd frontend ; npx ng test --watch=false  # test du composant racine (Vitest)
cd frontend ; npx cypress run            # E2E (API et front lancés)
```

## Accessibilité

Prise en compte des utilisateurs en situation de handicap :
- **contrastes conformes WCAG AA** : certaines couleurs des maquettes ont été foncées pour atteindre le ratio minimal ;
- **libellés** associés à chaque champ, messages d'erreur reliés au champ (`aria-describedby`) et annoncés (`role="alert"`) ;
- **navigation au clavier** : boîte de confirmation native (`<dialog>`), fermeture des menus avec Échap ;
- **lecteurs d'écran** : nombre de fichiers affichés annoncé (`aria-live`), dates en `<time datetime>`, icônes décoratives masquées (`aria-hidden`) ;
- **score Lighthouse Accessibilité : 100**, sur ordinateur et sur mobile (voir `PERF.md`).

## Utilisation de l'IA

L'US05 (historique « Mon espace ») a été générée avec ChatGPT à partir d'un brief, puis **relue, testée et corrigée** avant d'être fusionnée (branche `feature/us05-history`). Le brief, la réponse brute de l'IA et le rapport de revue (erreurs trouvées et corrections) sont dans [`docs/ai/`](docs/ai/).

## Choix et limites

Choix acceptables pour ce projet, avec ce qu'il faudrait en production :

| Dans ce projet | En production |
|---|---|
| Fichiers sur le disque local | stockage objet (S3 ou équivalent), chiffré |
| API lancée avec Maven, seule la base dans Docker | API conteneurisée, déployée par un pipeline CI/CD |
| HTTP en local | HTTPS via un reverse proxy (Nginx) |
| Pas de limitation du nombre de requêtes | rate limiting sur la connexion et l'upload (Bucket4j ou `limit_req` Nginx) |
| Token JWT dans le `localStorage` | cookie `HttpOnly` |
| Le front charge le fichier en mémoire avant de l'enregistrer | téléchargement en flux direct via un lien signé |
| Secrets dans `backend/.env` | gestionnaire de secrets (Vault, AWS Secrets Manager) |

Détail des limites et améliorations : sections « Limites » de `TESTING.md`, `SECURITY.md` et `PERF.md`.

## Troubleshooting

| Symptôme | Cause | Solution |
|---|---|---|
| L'API ne démarre pas : port 8080 déjà utilisé | une autre application écoute sur le port | `Get-NetTCPConnection -LocalPort 8080` pour trouver le processus, puis l'arrêter |
| L'API ne démarre pas : `jwt.secret` introuvable ou clé trop courte | `backend/.env` absent, ou `JWT_SECRET` laissé à sa valeur d'exemple | lancer le script d'installation, ou générer un secret de 32 octets (section Installation) ; lancer l'API depuis `backend` |
| L'API ne démarre pas après une modification de `01-schema.sql` | le schéma n'est appliqué qu'à la création du volume | `docker compose down -v` dans `backend` (supprime les données) |
| Erreur Docker au démarrage de l'API ou des tests | Docker Desktop n'est pas démarré | démarrer Docker Desktop |
| `./mvnw: Permission denied` (Mac/Linux) | droit d'exécution manquant | `chmod +x backend/mvnw` (corrigé dans le dépôt) |
| Windows refuse de lancer `install.ps1` | stratégie d'exécution des scripts | `powershell -ExecutionPolicy Bypass -File .\scripts\install.ps1` |
| Erreur CORS dans le navigateur | front servi sur une autre adresse que `http://localhost:4200` | adapter `CORS_ALLOWED_ORIGINS` et `FRONTEND_URL` |
| Un lien de téléchargement répond « introuvable » après expiration | la purge de 3 h a supprimé le fichier et ses données (US10) | comportement attendu ; avant la purge, le lien répond « expiré » |