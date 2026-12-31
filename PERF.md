# Suivi de performance – DataShare

## 1. Synthèse

| Mesure | Résultat | Objectif | Verdict |
|---|---|---|---|
| Téléchargement sous charge (20 utilisateurs) – p95 | **179 ms** | < 500 ms | ✅ |
| Téléchargement sous charge – taux d'erreurs | **0 %** | < 1 % | ✅ |
| Bundle initial du front (transféré) | **73 ko** (268 ko non compressé) | < 500 ko | ✅ |
| CSS par composant | 7,07 ko pour Mon espace | < 4 ko (avertissement), < 8 ko (erreur) | ⚠️ avertissement, documenté |
| Lighthouse ordinateur | Performances **100**, Accessibilité **100**, Bonnes pratiques **100** | ≥ 90 | ✅ |
| Lighthouse mobile (4G et processeur simulés) | Performances **99**, Accessibilité **100**, Bonnes pratiques **100** | ≥ 90 | ✅ |

Mesures réalisées le 30 décembre 2026, sur le poste de développement.

## 2. Test de charge du back (k6)

### 2.1 Endpoint testé et pourquoi
**`POST /api/download/{token}`**, le téléchargement d'un fichier par lien, est l'endpoint le plus critique de DataShare :
- c'est le cœur du produit : un fichier est uploadé une fois, mais son lien peut être téléchargé par de nombreux destinataires ;
- il est public, donc c'est lui qui peut recevoir le plus de trafic ;
- c'est le plus lourd : lecture en base, lecture du fichier sur le disque et envoi sur le réseau.

### 2.2 Scénario
Script : [`perf/k6/download-test.js`](perf/k6/download-test.js).

1. **Préparation**, exécutée une fois : création d'un compte, connexion et upload d'un fichier de **1 Mo**.
2. **Charge** : montée à **20 utilisateurs simultanés** en 30 s, maintien **1 min**, descente en 15 s. Chaque utilisateur télécharge le fichier, attend 1 s, puis recommence.
3. **Vérifications** à chaque téléchargement : code 200 et taille exacte de 1 Mo (`Content-Length`).
4. **Seuils fixés à l'avance** (le test échoue s'ils ne sont pas tenus) :
   - `http_req_duration` : p95 < 500 ms ;
   - `http_req_failed` : < 1 % ;
   - `checks` : > 99 %.

Le **p95** (95 % des requêtes sont plus rapides que cette valeur) est préféré à la moyenne, qui masque les lenteurs subies par une partie des utilisateurs.

### 2.3 Résultats

| Métrique | Valeur |
|---|---|
| Requêtes | 1 543 (1 540 téléchargements + 3 de préparation) |
| Débit | 14,6 requêtes/s, **15 Mo/s** reçus (1,6 Go au total) |
| Temps de réponse | moyenne **83 ms**, médiane **68 ms**, p90 128 ms, **p95 179 ms**, maximum 636 ms |
| Erreurs | **0 %** (0 sur 1 543) |
| Vérifications | **100 %** (3 080 sur 3 080) |
| Seuils | ✅ p95 < 500 ms · ✅ erreurs < 1 % · ✅ vérifications > 99 % |

![Résumé du test k6](docs/perf/k6-summary.png)

### 2.4 Métriques serveur pendant le test

| Moment | Processeur de l'API | Mémoire de l'API |
|---|---|---|
| Au repos | 0,1 % | ≈ 250 Mo |
| Sous charge (20 utilisateurs, 15 Mo/s) | 0,4 % | ≈ 190 Mo |

Processus de l'API identifié par le port 8080 (`Get-NetTCPConnection -LocalPort 8080`).

![Charge du poste pendant le test](docs/perf/server-load.png)
![Processus de l'API au repos](docs/perf/server-idle.png)

### 2.5 Interprétation
- **L'objectif est atteint avec une large marge** : le p95 de 179 ms est près de 3 fois plus bas que le seuil, pour des fichiers de 1 Mo.
- **Aucune erreur et aucun fichier incomplet** sur plus de 1 500 téléchargements : l'API reste fiable sous charge simultanée.
- **Le pic à 636 ms est isolé** : il correspond au démarrage à froid (la JVM n'a pas encore optimisé le code au moment des premières requêtes). Le p95 montre qu'il ne représente pas le comportement normal.
- **L'API consomme peu** : moins de 1 % du processeur de la machine, et une mémoire stable entre 190 et 250 Mo, sans fuite. Servir un fichier est un travail léger : lecture du disque et recopie sur le réseau, sans calcul.
- **La charge du poste (≈ 33 %) vient surtout de Docker** : k6, qui génère les 20 utilisateurs, et la couche réseau de Docker, qui fait transiter 15 Mo/s vers l'API. C'est un effet de la mesure : le générateur de charge tourne sur la même machine que l'application.

### 2.6 Limites du test
- L'API, la base et k6 tournent sur le **même poste de développement** : les chiffres sont une **référence** pour comparer les versions entre elles, pas une prévision de la capacité d'un serveur de production.
- Le test porte sur des fichiers de 1 Mo. Le téléchargement de très gros fichiers (jusqu'à 1 Go) n'est pas mesuré : voir section 5.

## 3. Budget de performance du front

### 3.1 Taille du bundle (build de production)

Budgets définis dans `frontend/angular.json` et vérifiés automatiquement à chaque build :

| Budget | Avertissement | Erreur | Mesuré | Verdict |
|---|---|---|---|---|
| Bundle initial | 500 ko | 1 Mo | **268 ko** non compressé, **73 ko** transférés | ✅ |
| CSS d'un composant | 4 ko | 8 ko | 7,07 ko (`my-space.scss`) | ⚠️ avertissement |

| Fichier chargé à l'ouverture | Taille | Transférée |
|---|---|---|
| `main.js` | 263,65 ko | 71,94 ko |
| `styles.css` | 4,32 ko | 1,11 ko |

**Chargement à la demande (lazy loading)** : chaque page est dans son propre fichier, téléchargé seulement quand l'utilisateur l'ouvre :

| Page | Taille | Transférée |
|---|---|---|
| Mon espace | 22,48 ko | 5,46 ko |
| Upload | 9,32 ko | 3,08 ko |
| Téléchargement | 5,48 ko | 1,99 ko |
| Inscription | 4,19 ko | 1,53 ko |
| Connexion | 2,90 ko | 1,21 ko |

**Avertissement sur `my-space.scss`** : la page Mon espace est la plus riche de l'application (menu latéral, menu mobile, filtres, liste, menu d'actions mobile, boîte de confirmation). Son CSS dépasse le seuil d'avertissement, mais reste sous le seuil d'erreur.
- **Décision** : avertissement accepté et documenté. Le budget n'est pas relevé pour le faire disparaître.
- **Impact** : négligeable. Ce CSS n'est chargé que sur Mon espace, et la page entière ne pèse que 5,46 ko transférés.
- **Amélioration** : déplacer les styles partagés (menu latéral, boîte de dialogue) dans les styles globaux.

![Budget du build de production](docs/perf/build-budget.png)

### 3.2 Performance dans le navigateur (Lighthouse)

Audit de la version de production (`ng serve --configuration production`), page de connexion, en navigation privée.

| Métrique | Ordinateur | Mobile (4G et processeur simulés) | Seuil « bon » |
|---|---|---|---|
| Score Performances | **100** | **99** | ≥ 90 |
| Score Accessibilité | **100** | **100** | ≥ 90 |
| Score Bonnes pratiques | **100** | **100** | ≥ 90 |
| First Contentful Paint (premier affichage) | 0,2 s | 0,6 s | < 1,8 s |
| Largest Contentful Paint (affichage principal) | 0,2 s | 0,6 s | < 2,5 s |
| Total Blocking Time (page bloquée) | 0 ms | 110 ms | < 200 ms |
| Cumulative Layout Shift (stabilité visuelle) | 0 | 0 | < 0,1 |
| Speed Index | 0,2 s | 0,6 s | < 3,4 s |

**Interprétation** : le bundle initial léger (73 ko transférés) et le chargement à la demande des pages donnent un affichage quasi immédiat. Le mode mobile, qui simule une connexion 4G lente et un téléphone d'entrée de gamme, reste à 99. Ses 110 ms de TBT correspondent au démarrage d'Angular sur un processeur ralenti, et restent sous le seuil de 200 ms. Le score de **100 en accessibilité** confirme la prise en compte des utilisateurs en situation de handicap : contrastes, libellés des champs, structure des titres.

![Lighthouse ordinateur](docs/perf/lighthouse-desktop.png)
![Lighthouse mobile](docs/perf/lighthouse-mobile.png)

## 4. Suivi des métriques

Valeurs de référence à comparer à chaque version et après chaque mise à jour des dépendances (voir `MAINTENANCE.md`) :

| Métrique | Référence | Seuil d'alerte | Outil |
|---|---|---|---|
| Temps de réponse du téléchargement (p95) | 179 ms | > 500 ms | k6 (`perf/k6/download-test.js`) |
| Taux d'erreurs sous charge | 0 % | > 1 % | k6 |
| Débit du téléchargement | 15 Mo/s pour 20 utilisateurs | baisse > 20 % | k6 |
| Bundle initial transféré | 73 ko | > 500 ko | `ng build` (budget Angular) |
| Plus gros fichier de page | 22,5 ko (Mon espace) | > 100 ko | `ng build` |
| CSS d'un composant | 7,07 ko | > 8 ko (erreur de build) | `ng build` |
| LCP mobile | 0,6 s | > 2,5 s | Lighthouse |
| TBT mobile | 110 ms | > 200 ms | Lighthouse |
| Mémoire de l'API | 190 à 250 Mo | croissance continue (fuite) | Gestionnaire des tâches |
| Taille maximale d'un fichier uploadé | 1 Go (règle US01) | — | contrôlée par l'API (test FS1) |
| Espace occupé par le stockage | — | à surveiller selon le disque | `Get-ChildItem backend\storage \| Measure-Object Length -Sum` |

La purge quotidienne (US10) limite la croissance du stockage : un fichier ne reste pas plus de 7 jours, plus au maximum 24 h avant la purge suivante.

## 5. Limites et améliorations

| Limite | Amélioration |
|---|---|
| Mesures sur le poste de développement, générateur de charge sur la même machine | test de charge sur un environnement dédié, avec k6 sur une autre machine |
| Pas de métriques serveur exposées en continu | exposer les métriques de Spring (Actuator + Micrometer) vers Prometheus et Grafana : temps de réponse, mémoire JVM, requêtes par seconde |
| Le front charge tout le fichier en mémoire (Blob) avant de l'enregistrer : coûteux pour un fichier proche de 1 Go | téléchargement en flux direct par le navigateur, via un lien signé à durée courte |
| Seul le téléchargement est testé en charge | ajouter un scénario k6 sur l'upload |
| CSS de Mon espace au-dessus du budget d'avertissement | factoriser les styles partagés dans les styles globaux |

## 6. Reproduire les mesures

```powershell
# Test de charge (l'API doit tourner : .\mvnw.cmd spring-boot:run dans backend)
docker run --rm -i -v "C:\Users\moham\datashare\perf\k6:/scripts" grafana/k6:2.4.0 run /scripts/download-test.js

# Budget du front
cd frontend
npx ng build

# Lighthouse : servir la version de production, puis Chrome (navigation privée) > F12 > Lighthouse
npx ng serve --configuration production
```

## 7. Troubleshooting

| Symptôme | Cause | Solution |
|---|---|---|
| k6 : « moduleSpecifier couldn't be found on local disk » | le dossier relié au conteneur (`-v`) ne contenait pas le script : chemin relatif depuis un mauvais dossier | donner le chemin complet du dossier `perf\k6` dans `-v` |
| Lighthouse : scores très bas sur `ng serve` | le serveur de développement sert une version non optimisée | mesurer la version de production : `ng serve --configuration production` |
| Capture serveur peu lisible | plusieurs processus Java (l'API et l'extension Java de VS Code) | identifier l'API par son port : `Get-NetTCPConnection -LocalPort 8080 -State Listen` |