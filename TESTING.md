# Plan de tests – DataShare

## 1. Synthèse

| Niveau | Outils | Tests | Résultat |
|---|---|---|---|
| Back – unitaires | JUnit 5, Mockito, AssertJ | 24 | ✅ 0 échec |
| Back – intégration | SpringBootTest, MockMvc, Testcontainers (PostgreSQL 17) | 36 | ✅ 0 échec |
| E2E | Cypress 16, sur l'application complète (front + API + base + disque) | 4 (3 scénarios critiques) | ✅ 0 échec |

**Couverture du back (JaCoCo) : 94 % des instructions**, 77 % des branches, 95 % des lignes. Objectif : 70 % ✅. Couverture de départ : 14 %.

Périmètre : les fonctionnalités du MVP (US01 à US06) et les deux fonctionnalités avancées retenues (US09 mot de passe, US10 expiration et purge). L'US07 (upload anonyme) et l'US08 (tags), optionnelles, ne sont pas réalisées et ne sont donc pas testées.

Légende : **N** = cas nominal · **E** = cas d'erreur

## 2. Back – tests unitaires (JUnit 5 + Mockito)

Une classe est testée seule : ses dépendances (repositories, encodeur, stockage) sont remplacées par des mocks. Ces tests couvrent les cas difficiles à provoquer avec une vraie requête.

### AuthService – US03, US04
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| A1 | N | Inscription | email normalisé (minuscules, sans espaces), seul le hash du mot de passe est enregistré |
| A2 | E | Email déjà utilisé, autre casse | `EmailAlreadyUsedException`, rien n'est enregistré |
| A3 | N | Connexion valide | token et durée de validité renvoyés |
| A4 | E | Mauvais mot de passe | `InvalidCredentialsException`, aucun token généré |
| A5 | E | Email inconnu | même refus, sans comparaison de mot de passe |

### JwtService (objet réel, sans mock) – US03, US04
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| J1 | N | Génération | le token redonne l'email de l'utilisateur |
| J2 | E | Token signé avec une autre clé | refusé |
| J3 | E | Token expiré | `ExpiredJwtException` |
| J4 | E | Chaîne qui n'est pas un JWT | refusée |

### StorageService (dossier temporaire réel) – US01, US06
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| ST1 | N | Démarrage | dossier de stockage créé |
| ST2 | N | Écriture puis lecture | contenu identique |
| ST3 | N | Suppression | fichier effacé, suppression d'un fichier absent sans erreur |
| ST4 | E | Chemin en `../` | refusé (pas d'accès hors du dossier de stockage) |
| ST5 | E | Même nom écrit deux fois | `StorageException`, un fichier n'est jamais écrasé |

### FileService – US01, US09
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| FS1 | E | Fichier de 1 Go + 1 octet (simulé) | `FileTooLargeException`, rien n'est écrit |
| FS2 | E | Fichier illisible | 400, aucune ligne créée |
| FS3 | E | Panne de la base après l'écriture sur disque | le fichier écrit est supprimé (pas d'orphelin) |
| FS4 | E | Utilisateur du token disparu | 401 |
| FS5 | E | Nom `../../secret/rapport.pdf` | réduit à `rapport.pdf` |
| FS6 | E | Fichier sans nom | nom par défaut « fichier » |
| FS7 | N | Deux uploads | tokens aléatoires de 43 caractères et noms de stockage UUID, tous uniques |

### DownloadService – US02, US09
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| DS1 | E | Ligne en base, fichier absent du disque | 404 propre, pas d'erreur 500 |
| DS2 | E | Mot de passe vide sur un fichier protégé | refusé sans calcul BCrypt |

### FilePurgeService – US10
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| FP1 | E | Le disque refuse de supprimer un fichier | la purge continue avec les autres, la ligne en échec est gardée pour être retentée |

## 3. Back – tests d'intégration (SpringBootTest + MockMvc + Testcontainers)

L'application complète est démarrée et reçoit de vraies requêtes HTTP simulées : filtre JWT, Spring Security, validation, controllers, services, vraie base PostgreSQL 17 créée avec le même script `db/init/01-schema.sql` qu'en développement, et vrai disque.

### Authentification – US03, US04
| # | Type | Cas | Réponse attendue |
|---|---|---|---|
| I1 | N | Inscription | 201, mot de passe jamais renvoyé, hash BCrypt en base |
| I2 | E | Email déjà inscrit (autre casse) | 409 |
| I3 | E | Email mal formé | 400 |
| I4 | E | Mot de passe de moins de 8 caractères | 400 |
| I5 | N | Connexion | 200, token et durée de validité |
| I6 | E | Mauvais mot de passe | 401 |
| I7 | E | Email inconnu | 401, même message qu'un mauvais mot de passe |
| I8 | E | JSON invalide | 400 |
| I9 | E | Route protégée sans token | 401 |
| I10 | E | Route protégée avec un faux token | 401 |
| I11 | N | Route protégée avec le token de connexion | 200 |

### Fichiers – US01, US05, US06, US09, US10
| # | Type | Cas | Réponse attendue |
|---|---|---|---|
| F1 | N | Upload | 201, lien unique, expiration à la durée choisie, fichier écrit sur le disque |
| F2 | N | Upload avec mot de passe | seul un hash BCrypt est enregistré |
| F3 | E | Fichier vide | 400 |
| F4 | E | Requête sans fichier | 400 |
| F5 | E | Extension interdite (`.EXE`) | 400, rien n'est enregistré |
| F6 | E | Expiration de 8 jours | 400 |
| F7 | E | Mot de passe de moins de 6 caractères | 400 |
| F8 | E | Upload sans token | 401 |
| F9 | N | Historique | uniquement les fichiers de l'utilisateur, du plus récent au plus ancien |
| F10 | N | Fichier expiré | listé avec le statut `EXPIRED` |
| F11 | N | Suppression par le propriétaire | 204, ligne et fichier sur disque supprimés |
| F12 | E | Suppression du fichier d'un autre utilisateur | 404 et fichier intact (protection IDOR) |
| F13 | E | Suppression d'un identifiant inconnu | 404 |

### Téléchargement – US02, US09, US10 (destinataire non connecté)
| # | Type | Cas | Réponse attendue |
|---|---|---|---|
| D1 | N | Informations du lien | nom, type, taille, date d'expiration, protégé ou non |
| D2 | N | Téléchargement | contenu identique, `application/octet-stream`, `attachment`, `nosniff` |
| D3 | N | Nom accentué | nom transmis en UTF-8 |
| D4 | E | Lien inconnu | 404 |
| D5 | E | Lien expiré, pas encore purgé | 410 |
| D6 | N | Fichier protégé | annoncé comme protégé |
| D7 | E | Fichier protégé sans mot de passe | 401 |
| D8 | E | Mauvais mot de passe | 401 |
| D9 | N | Bon mot de passe | 200, contenu identique |

### Purge – US10
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| P1 | N | Purge | seul le fichier expiré est supprimé, du disque et de la base ; le fichier valide n'est pas touché |
| P2 | N | Deuxième purge | ne trouve plus rien ; le lien purgé renvoie 404 |

### Démarrage
| # | Type | Cas | Résultat attendu |
|---|---|---|---|
| — | N | `contextLoads` | l'application démarre et les entités JPA correspondent au schéma SQL (`ddl-auto: validate`) |

## 4. Tests end-to-end (Cypress)

Les tests pilotent un vrai navigateur sur l'**application complète** en fonctionnement : front Angular, API Spring Boot, PostgreSQL et stockage disque. Aucune réponse de l'API n'est simulée.

| Scénario critique | Fichier | Vérifications |
|---|---|---|
| 1. Compte utilisateur – US03, US04, US05 | `account.cy.ts` | inscription avec connexion automatique, Mon espace vide, déconnexion (session effacée), reconnexion ; mauvais mot de passe : message d'erreur et aucune connexion |
| 2. Partage de fichier – US01, US02, US05 | `share.cy.ts` | upload par l'écran, lien affiché, fichier visible dans Mon espace, puis téléchargement par un destinataire non connecté d'un fichier identique à l'original |
| 3. Fichier protégé – US09 | `protected-file.cy.ts` | champ mot de passe affiché, bouton désactivé tant qu'il est vide, mauvais mot de passe refusé avec message, téléchargement du fichier identique avec le bon |

Les comptes créés par les tests utilisent un email unique (`e2e-<horodatage>@mail.com`) : les tests ne dépendent d'aucune donnée existante et ne se gênent pas entre eux.

## 5. Critères d'acceptation

Une version est acceptée si **tous** ces critères sont remplis :

| Critère | Mesure |
|---|---|
| Aucun test back en échec | `mvnw clean test` : `Failures: 0, Errors: 0` |
| Couverture du back ≥ 70 % des instructions | rapport JaCoCo, ligne Total |
| Chaque fonctionnalité réalisée (US01 à US06, US09, US10) a au moins un test nominal et ses cas d'erreur principaux | tableaux des sections 2 et 3 |
| Les règles de sécurité sont prouvées par un test | hash BCrypt (I1, F2), 401 sans token ou avec un token invalide (I9, I10, J2, J3), IDOR (F12), extensions interdites (F5), chemins `../` refusés (ST4, FS5) |
| Les 3 scénarios E2E critiques passent | `npx cypress run` : « All specs passed! » |

Pour chaque cas, un test est réussi si le code HTTP **et** le contenu de la réponse (message, champs, fichier téléchargé) correspondent exactement à l'attendu.

## 6. Instructions d'exécution

### Prérequis
- JDK 21, Node.js 22 et Docker Desktop **démarré** (les tests d'intégration lancent un PostgreSQL jetable avec Testcontainers).

### Tests du back (unitaires + intégration)
```powershell
cd backend
.\mvnw.cmd clean test
```
Rapport de couverture : `backend/target/site/jacoco/index.html`.

Les tests n'utilisent ni le fichier `.env` ni la base de développement : le profil `test` (`src/test/resources/application-test.yaml`) fournit un secret JWT de test, un stockage jetable dans `target/` et désactive la purge planifiée.

### Tests E2E
L'application doit tourner pendant les tests :
```powershell
# Terminal 1 : base + API (port 8080)
cd backend
.\mvnw.cmd spring-boot:run

# Terminal 2 : front (port 4200)
cd frontend
npx ng serve

# Terminal 3 : tests
cd frontend
npx cypress run
```
`npx cypress open` ouvre l'interface graphique pour suivre les scénarios pas à pas.

## 7. Couverture de code

Seuil minimal indicatif : **70 %**, mesuré en couverture des instructions par JaCoCo.

| Mesure | Départ | Final |
|---|---|---|
| Instructions | 14 % | **94 %** (1 229 / 1 295) |
| Branches | 0 % | 77 % (57 / 74) |
| Lignes | — | 95 % (299 / 315) |

![Rapport de couverture JaCoCo du back](docs/tests/coverage-backend.png)

**Choix de mesure :** le code généré par Lombok (getters, setters…) est exclu par `backend/lombok.config` (`lombok.addLombokGeneratedAnnotation = true`), pour que la mesure ne porte que sur le code écrit. Ce fichier est versionné, donc le chiffre est le même sur toutes les machines.

**Code non couvert :** du code défensif ou généré, qu'aucun scénario réel ne déclenche :
- le gestionnaire d'erreur 500 inattendue et le refus d'un fichier de plus de 1 Go au niveau de Tomcat (package `exception`) ;
- les vérifications de `null` générées par MapStruct (branches du package `mapper`) ;
- la méthode `main()`.

Tout le code métier, les controllers et la sécurité sont couverts.

### Résultats des tests E2E

![Résultats des tests Cypress](docs/tests/e2e-results.png)

## 8. Limites et améliorations

- **Tests unitaires du front** : non réalisés. La consigne demande des tests unitaires sur les fonctionnalités du MVP, couvertes côté back, et des tests E2E, qui couvrent le front de bout en bout. Les tests unitaires des composants Angular (Vitest, déjà installé avec Angular) seraient une amélioration.
- **Base des tests E2E** : les scénarios s'exécutent sur la base de développement et y laissent des comptes `e2e-…`. En production, on les lancerait en intégration continue sur une base jetable.
- **Fichier de plus de 1 Go** : testé en unitaire avec un fichier simulé (FS1). Un vrai envoi de 1 Go n'est pas rejoué à chaque exécution des tests, pour garder des tests rapides.

## 9. Troubleshooting

| Symptôme | Cause | Solution |
|---|---|---|
| Les tests d'intégration échouent sans démarrer | Docker Desktop n'est pas lancé : Testcontainers ne peut pas créer le PostgreSQL de test | démarrer Docker Desktop, puis relancer |
| Cypress : « `Cypress.env()` was removed in Cypress version 16.0.0 » | `Cypress.env()` a été supprimé dans Cypress 16 | adresse de l'API écrite en constante dans `cypress/support/commands.ts` |
| L'API ne démarre plus après une modification de `01-schema.sql` | le script n'est exécuté qu'à la création du volume PostgreSQL : la base de dev garde l'ancien schéma | `docker compose down -v` dans `backend`, puis relancer l'API |
| Les messages accentués des réponses ne correspondent pas dans les tests | MockMvc lisait les réponses en ISO-8859-1 | `defaultResponseCharacterEncoding(UTF-8)` dans `AbstractIntegrationTest` |