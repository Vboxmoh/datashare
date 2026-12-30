# Documentation de maintenance – DataShare

## 1. Dépendances suivies

### Back (`backend/pom.xml`)
| Dépendance | Version | Remarque |
|---|---|---|
| Java (JDK) | 21 (LTS) | version cible du compilateur |
| Spring Boot (parent) | 4.2.1 | fixe aussi les versions de Spring, Hibernate, Jackson, Tomcat, du pilote PostgreSQL, de Lombok et de Testcontainers |
| MapStruct | 1.6.3 | + `lombok-mapstruct-binding` 0.2.0, qui doit rester compatible avec Lombok |
| JJWT | 0.13.0 | **sous surveillance** : CVE-2026-142242, non exploitable dans DataShare (voir `SECURITY.md`) |
| JaCoCo | 0.8.13 | mesure de couverture |

### Front (`frontend/package.json`)
| Dépendance | Version | Remarque |
|---|---|---|
| Node.js / npm | 22 / 10.9 | environnement d'exécution et de build |
| Angular | 22.3 | framework du front |
| Cypress | 16.7 | tests E2E |

### Images et outils Docker
| Image | Version épinglée | Usage |
|---|---|---|
| `postgres` | `17-alpine` | base de données (`backend/compose.yaml`, tests Testcontainers) |
| `aquasec/trivy` | `0.77.0` | scans de sécurité |
| `grafana/k6` | `2.4.0` | test de charge |

**Règle :** aucune image ni aucun outil en `latest`. Une version épinglée donne des résultats reproductibles et une mise à jour décidée, jamais subie.

## 2. Fréquence des mises à jour

| Type de mise à jour | Exemple | Fréquence | Délai |
|---|---|---|---|
| **Correctif de sécurité** (faille critique ou élevée, **exploitable** dans DataShare) | nouvelle CVE détectée par Trivy ou `npm audit` | **dès sa publication** | sous 48 h pour une faille critique, sous 1 semaine pour une faille élevée |
| **Contrôle de sécurité** (scans) | `npm audit`, Trivy sur le jar et les secrets | **mensuel**, et avant chaque mise en production | — |
| **Version corrective** | Spring Boot 4.2.1 → 4.2.2 | **mensuelle** | — |
| **Version mineure** | Spring Boot 4.2 → 4.3, Angular 22.3 → 22.4 | **trimestrielle** | — |
| **Version majeure** | Spring Boot 4 → 5, Angular 22 → 23, PostgreSQL 17 → 18 | **planifiée**, au plus tard avant la fin du support de la version utilisée | une majeure à la fois |

Repères de calendrier :
- **Angular** sort une version majeure tous les 6 mois ; chaque majeure reste corrigée pendant 18 mois.
- **Spring Boot** sort une version mineure tous les 6 mois.
- **PostgreSQL** sort une version majeure par an.
- **Java** sort une version LTS tous les 2 ans.

**Surveillance de JJWT :** à chaque contrôle mensuel, vérifier si une version corrigeant CVE-2026-142242 est publiée. Si oui, l'installer selon la procédure de la section 3, sans attendre le cycle trimestriel.

## 3. Procédure de mise à jour

### 3.1 Étapes communes (back et front)

1. **Partir d'une base saine** : `main` à jour, tous les tests verts.
2. **Créer une branche dédiée**, une par mise à jour : `git switch -c chore/deps-spring-boot-4.2.2`.
3. **Lire les notes de version** (release notes) de la nouvelle version, surtout la partie « breaking changes ». Pour une majeure, lire aussi le guide de migration officiel.
4. **Modifier une seule dépendance** (ou un seul groupe lié, par exemple toutes les dépendances `@angular/*` ensemble).
5. **Lancer toute la batterie de contrôles** (section 3.4).
6. **Commiter** au format Conventional Commits : `chore(deps): bump spring-boot to 4.2.2`.
7. **Fusionner** dans `main` seulement si tous les contrôles sont verts. Sinon, corriger sur la branche, ou abandonner la mise à jour et noter pourquoi.

### 3.2 Back (Maven)

```powershell
cd backend
.\mvnw.cmd versions:display-parent-updates        # nouvelle version de Spring Boot ?
.\mvnw.cmd versions:display-property-updates      # MapStruct, JJWT, JaCoCo (versions déclarées en propriétés)
.\mvnw.cmd versions:display-dependency-updates    # toutes les autres dépendances
```
- **Spring Boot** : changer la version du `<parent>` dans `pom.xml`. C'est la mise à jour la plus importante, car elle fait évoluer en une fois Spring, Hibernate, Jackson, Tomcat et le pilote PostgreSQL, testés ensemble par l'équipe Spring.
- **MapStruct, JJWT, JaCoCo** : changer la propriété correspondante (`mapstruct.version`, `jjwt.version`, `jacoco.version`).
- Après chaque modification : `.\mvnw.cmd clean test` (le `clean` évite les classes générées périmées par MapStruct et Lombok).

### 3.3 Front (npm)

```powershell
cd frontend
npm outdated          # liste les dépendances qui ont une version plus récente
npm audit             # failles connues
```
- **Correctifs et mineures** : `npm update`, qui respecte les plages de versions de `package.json`, puis vérification du `package-lock.json` modifié.
- **Angular, version majeure** : toujours avec l'outil officiel, **une majeure à la fois** (22 → 23, jamais 22 → 24) :
  ```powershell
  npx ng update @angular/core @angular/cli
  ```
  `ng update` modifie aussi le code quand une API a changé (migrations automatiques).
- **Ne jamais utiliser `npm audit fix --force`** : la commande peut installer des versions majeures sans vérification.
- **Installer à l'identique** sur une autre machine ou en CI : `npm ci`, qui installe exactement les versions du `package-lock.json`.

### 3.4 Contrôles obligatoires avant de fusionner

| Contrôle | Commande | Critère |
|---|---|---|
| Tests back (unitaires + intégration) | `.\mvnw.cmd clean test` | 0 échec, couverture JaCoCo ≥ 70 % |
| Démarrage de l'application | `.\mvnw.cmd spring-boot:run` | démarre sans erreur ; `ddl-auto: validate` confirme que les entités correspondent toujours au schéma |
| Build du front et budget | `npx ng build` | aucun budget en erreur |
| Tests E2E | `npx cypress run` | les 3 scénarios critiques passent |
| Sécurité | `npm audit`, Trivy sur le jar (voir `SECURITY.md`) | aucune nouvelle faille critique ou élevée exploitable |
| Performance (versions majeures) | k6 (voir `PERF.md`) | p95 du téléchargement < 500 ms, pas de dégradation de plus de 20 % par rapport à la référence |

### 3.5 Images Docker

- **PostgreSQL, version mineure** (17.x) : l'image `17-alpine` suit automatiquement les correctifs de la 17 avec `docker compose pull`. Sans risque pour les données.
- **PostgreSQL, version majeure** (17 → 18) : **les fichiers de données ne sont pas compatibles d'une majeure à l'autre**. Procédure :
  1. sauvegarder la base : `pg_dump` ;
  2. changer l'image dans `backend/compose.yaml` et dans `AbstractIntegrationTest` (les deux doivent rester identiques) ;
  3. recréer le volume : `docker compose down -v` ;
  4. restaurer la sauvegarde : `psql` ;
  5. lancer tous les contrôles.
- **Trivy et k6** : changer le numéro de version dans les commandes de `SECURITY.md` et `PERF.md`, puis relancer les scans et le test de charge pour obtenir une nouvelle référence.

## 4. Risques et parades

| Risque | Exemple | Parade |
|---|---|---|
| **Changement cassant** (breaking change) | Cypress 15 → 16 a supprimé `Cypress.env()` : tous les tests E2E échouaient | lire les notes de version ; une mise à jour à la fois ; tests E2E obligatoires |
| **Incompatibilité entre dépendances** | une nouvelle version de Lombok non prise en charge par `lombok-mapstruct-binding` empêche la génération des mappers | mettre à jour ensemble les dépendances liées ; `mvnw clean test` détecte l'erreur à la compilation |
| **Schéma de base modifié par une nouvelle version d'Hibernate** | une entité n'est plus interprétée de la même façon | `ddl-auto: validate` arrête l'application au démarrage au lieu de modifier la base ; test `contextLoads` |
| **Comportement modifié sans erreur** | une nouvelle version de Jackson change le format d'une date dans le JSON | tests d'intégration sur le contenu des réponses (`jsonPath`), et pas seulement sur les codes HTTP |
| **Données incompatibles** | passage à PostgreSQL 18 sur un volume créé en 17 | sauvegarde `pg_dump` avant toute majeure (section 3.5) |
| **Version d'outil non maîtrisée** | une image `latest` qui change du jour au lendemain, ou une version compromise d'un outil | versions épinglées (section 1), lockfile `package-lock.json`, `npm ci` |
| **Régression de sécurité** | une nouvelle dépendance indirecte apporte une faille | scans Trivy et `npm audit` après chaque mise à jour |
| **Régression de performance** | une majeure ralentit les téléchargements | test k6 comparé à la référence de `PERF.md` |
| **Ne pas mettre à jour** | rester sur une version qui n'est plus corrigée | fréquences de la section 2 ; anticiper la fin du support |

## 5. Retour arrière

Chaque mise à jour est un commit séparé sur une branche dédiée :
- **avant la fusion** : supprimer la branche, `main` n'a pas été touché ;
- **après la fusion** : `git revert <commit>` annule la mise à jour sans réécrire l'historique, puis `mvnw clean test` ou `npm ci` réinstalle les anciennes versions ;
- **PostgreSQL** : restaurer la sauvegarde `pg_dump` faite avant la mise à jour.

## 6. Améliorations

- **Automatiser la détection** avec Dependabot ou Renovate : une pull request est créée automatiquement pour chaque nouvelle version, avec ses notes de version.
- **Intégration continue** : lancer automatiquement la batterie de contrôles de la section 3.4 sur chaque pull request, pour ne fusionner que des mises à jour vérifiées.
- **Scans planifiés** en CI : Trivy et `npm audit` chaque semaine, avec alerte en cas de nouvelle faille.