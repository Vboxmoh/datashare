# Garantie de sécurité – DataShare

## 1. Synthèse

| Scan | Outil | Cible | Résultat |
|---|---|---|---|
| Dépendances du front | `npm audit` | `frontend/package-lock.json` (≈ 900 paquets) | ✅ **0 vulnérabilité** |
| Dépendances du back | Trivy 0.77.0 | bibliothèques embarquées dans le jar de l'API | ⚠️ **1 vulnérabilité HIGH**, non exploitable dans DataShare (section 3) |
| Secrets publiés | Trivy 0.77.0 | dépôt GitHub (code versionné) | ✅ **0 secret** |

Date des scans : 30 décembre 2026.

## 2. Scans réalisés

### 2.1 Dépendances du front – `npm audit`

`npm audit` compare chaque paquet installé (directement ou indirectement) avec la base des failles connues de npm.

```powershell
cd frontend
npm audit                 # toutes les dépendances, outils de dev compris (Angular CLI, Cypress…)
npm audit --omit=dev      # uniquement les dépendances embarquées dans l'application livrée
```

Résultat : `found 0 vulnerabilities` pour les deux commandes.

![Résultat de npm audit](docs/security/npm-audit.png)

### 2.2 Dépendances du back – Trivy sur le jar

Le back est construit en un seul jar qui contient toutes les bibliothèques réellement embarquées (Spring, Hibernate, pilote PostgreSQL, JJWT…). Trivy analyse ce jar : c'est exactement ce qui partirait en production.

```powershell
cd backend
.\mvnw.cmd -DskipTests package
docker run --rm -v trivy-cache:/root/.cache -v "${PWD}\target:/target" aquasec/trivy:0.77.0 rootfs --scanners vuln --timeout 15m /target/datashare-0.0.1-SNAPSHOT.jar
```

Résultat : **1 vulnérabilité au total** (CRITICAL 0, HIGH 1, MEDIUM 0, LOW 0).

| Bibliothèque | Version | CVE | Gravité | Version corrigée |
|---|---|---|---|---|
| `io.jsonwebtoken:jjwt-impl` | 0.13.0 | CVE-2026-142242 | HIGH | aucune à la date du scan |

![Résultat de Trivy sur le jar](docs/security/trivy-jar.png)

### 2.3 Secrets – Trivy sur le dépôt GitHub

Trivy cherche dans tout le code publié les secrets oubliés : mots de passe, clés d'API, clés privées, tokens.

```powershell
docker run --rm -v trivy-cache:/root/.cache aquasec/trivy:0.77.0 repo --scanners secret --offline-scan --skip-files backend/pom.xml https://github.com/Vboxmoh/datashare
```

Résultat : **aucun secret détecté**. Vérification complémentaire : `git ls-files` ne contient que `backend/.env.example` (valeurs factices), jamais le fichier `backend/.env` qui contient les vrais secrets.

![Résultat du scan des secrets](docs/security/trivy-secrets.png)

## 3. Analyse des résultats

### npm audit : 0 vulnérabilité
Les dépendances du front sont récentes (Angular 22, Cypress 16) et aucune faille connue ne les touche. Rien à corriger.

### Trivy : CVE-2026-142242 sur JJWT 0.13.0
**La faille :** JJWT jusqu'à 0.13.0 décompresse sans limite le contenu d'un **JWE** (token **chiffré**). Un attaquant qui connaît la **clé publique** du destinataire peut envoyer un petit JWE compressé (algorithmes RSA-OAEP, RSA1_5 ou ECDH-ES) qui gonfle à des centaines de mégaoctets en mémoire, ce qui provoque un déni de service.

**Exposition de DataShare : non exploitable.** L'attaque exige trois conditions, et aucune n'est remplie :

| Condition de l'attaque | DataShare |
|---|---|
| l'application traite des **JWE** (tokens chiffrés) | seuls des **JWS** (tokens signés) sont utilisés : `JwtService.extractEmail` appelle `parseSignedClaims` |
| le parseur est configuré pour **déchiffrer** (`decryptWith` ou `keyLocator`) | le parseur n'a que `verifyWith(key)` : un JWE ne peut pas être déchiffré, donc jamais décompressé, puisque la décompression a lieu après le déchiffrement |
| l'attaquant connaît une **clé publique** RSA ou ECDH | DataShare signe avec une **clé secrète symétrique** (HS256), jamais publiée ; il n'existe aucune clé publique |

Le scanner détecte la **présence** de la bibliothèque vulnérable, sans pouvoir savoir **comment** elle est utilisée. Dans DataShare, le code vulnérable n'est pas atteignable.

### Secrets : 0
Aucun secret n'est versionné. Les secrets (mot de passe de la base, clé JWT) sont dans `backend/.env`, ignoré par Git. Seul `backend/.env.example`, avec des valeurs factices, est publié pour documenter les variables attendues.

## 4. Décisions sur les résultats

| Résultat | Décision | Justification |
|---|---|---|
| CVE-2026-142242 (JJWT) | **Risque accepté, documenté et surveillé** | non exploitable (section 3) ; aucune version corrigée n'existe ; remplacer JJWT par une autre bibliothèque serait un changement lourd et risqué pour une faille qui ne touche pas l'application |
| Surveillance de JJWT | vérifier à chaque mise à jour des dépendances (voir `MAINTENANCE.md`) si une version corrigée est publiée, et l'installer dès sa sortie | supprimer la faille de la liste dès que possible, même non exploitable |
| Condition de réévaluation | si l'application utilise un jour des JWE ou des clés asymétriques, la faille devient exploitable et doit être traitée **avant** ce changement | la décision n'est valable que dans le contexte actuel |
| Versions des outils | Trivy épinglé en **0.77.0**, jamais `latest` | un scan reproductible, et un outil de sécurité dont on maîtrise la version |
| Méthode de scan du back | scanner le **jar construit** plutôt que le `pom.xml` | l'analyse du `pom.xml` doit reconstruire tout l'arbre de dépendances de Spring Boot : elle est lente et dépend de Maven Central (voir section 7) ; le jar contient exactement les bibliothèques livrées |

## 5. Décisions de sécurité de l'application

### Authentification (US03, US04)
- **Mots de passe** hashés et salés avec **BCrypt** ; jamais stockés ni renvoyés en clair (tests A1, I1).
- **JWT** signé en HS256 avec une clé d'au moins 32 octets fournie par variable d'environnement, valable **1 heure** (tests J1 à J4).
- **API sans état** (`SessionCreationPolicy.STATELESS`) : aucune session serveur. Le token voyage dans l'en-tête `Authorization`, pas dans un cookie : la protection CSRF de Spring est donc désactivée, car il n'y a pas de cookie qu'un site tiers pourrait faire envoyer automatiquement.
- **Pas d'énumération des comptes** : un email inconnu et un mauvais mot de passe reçoivent exactement la même réponse 401 (tests A5, I7).

### Autorisation (US05, US06)
- Toutes les routes sont protégées, sauf l'inscription, la connexion et le téléchargement par lien.
- **Protection IDOR** : un fichier est toujours cherché par `id` **et** propriétaire (`findByIdAndOwner_Email`). Le fichier d'un autre utilisateur répond **404**, et non 403, pour ne même pas révéler son existence (test F12).

### Upload (US01, US09)
- Taille maximale de **1 Go**, contrôlée à deux niveaux : Tomcat et le service (test FS1).
- **Extensions exécutables interdites**, quelle que soit la casse : `exe, bat, cmd, com, msi, scr, ps1, vbs, sh, jar` (test F5).
- **Nom de stockage UUID** : le nom choisi par l'utilisateur n'est jamais utilisé sur le disque. Il est nettoyé (chemins retirés) et gardé seulement pour l'affichage (test FS5).
- **Protection contre la traversée de répertoires** : tout chemin qui sortirait du dossier de stockage (`../`) est refusé, et un fichier existant n'est jamais écrasé (tests ST4, ST5).
- **Mot de passe de fichier** d'au moins 6 caractères, hashé en BCrypt, sans aucune récupération possible (tests F2, F7).

### Téléchargement (US02, US09)
- **Lien non prédictible** : token de 32 octets aléatoires (`SecureRandom`, 256 bits), encodé en Base64 URL (test FS7).
- **Fichier jamais interprété par le navigateur** : il est servi en `application/octet-stream`, avec `Content-Disposition: attachment` et `X-Content-Type-Options: nosniff`, quel que soit le type annoncé à l'upload. Un fichier HTML ou SVG piégé ne peut donc pas s'exécuter dans le navigateur du destinataire (test D2).
- Le type du fichier est affiché au destinataire **à titre d'information** seulement (US02) ; il ne sert jamais à servir le fichier.

### Données et configuration
- **Secrets hors du code** : `backend/.env`, ignoré par Git, et un modèle `backend/.env.example` publié.
- **CORS** limité à l'origine du front (`http://localhost:4200` par défaut), aux méthodes `GET`, `POST`, `DELETE` et aux en-têtes `Authorization` et `Content-Type`.
- **Validation côté client et côté serveur** : les formulaires Angular guident l'utilisateur, et le serveur revalide tout (Bean Validation, contrôles des services).
- **Erreurs sans fuite d'information** : les erreurs inattendues renvoient un message générique (« Une erreur interne est survenue »), sans trace technique.
- **Minimisation des données** : à l'expiration, la purge quotidienne supprime le fichier **et** ses données associées (US10, tests P1, P2).

## 6. Limites et améliorations

| Limite actuelle | Amélioration |
|---|---|
| HTTP en local | HTTPS via un reverse proxy (Nginx) placé devant le front et l'API |
| Pas de limitation du nombre de requêtes | rate limiting sur la connexion et l'upload (Bucket4j côté Spring, ou `limit_req` dans Nginx), contre le brute force et l'abus de stockage |
| Token JWT stocké dans le `localStorage` | cookie `HttpOnly`, illisible par le JavaScript, pour se protéger du vol de token en cas de faille XSS |
| Pas de révocation des tokens | liste de révocation ou tokens plus courts avec renouvellement |
| Contenu des fichiers non analysé | antivirus (ClamAV) à l'upload, et vérification du vrai type par son contenu, pas seulement par l'extension |
| Scans lancés à la main | scans automatiques à chaque push en intégration continue (Trivy, `npm audit`, Dependabot) |

## 7. Troubleshooting

| Symptôme | Cause | Solution |
|---|---|---|
| Trivy : `429 Too Many Requests` sur `repo.maven.apache.org` | pour analyser `pom.xml`, Trivy télécharge les descriptions des dépendances sur Maven Central, qui bloque l'adresse IP pendant 30 minutes | scanner le jar construit (section 2.2) ; pour les secrets, ignorer `pom.xml` et interdire les requêtes externes (`--skip-files backend/pom.xml --offline-scan`) |
| Trivy : `context deadline exceeded` sur `backend/pom.xml` | reconstruire hors ligne l'arbre complet des dépendances de Spring Boot dépasse le délai de 5 minutes | scanner le jar à la place du `pom.xml` |
| `mvnw -o package` : « has not been downloaded from it before » | le plugin qui fabrique le jar n'avait jamais été téléchargé, et le mode hors ligne (`-o`) interdit de le faire | relancer sans `-o` une fois le blocage de Maven Central levé |