# Rapport de revue technique — US05 développée par l'IA

## 1. Contexte

| Élément | Détail |
|---|---|
| User story | US05 — Historique des fichiers (« Mon espace ») |
| Outil | ChatGPT, 6.2 Sol instantané |
| Date | 29 décembre 2026 |
| Branche | `feature/us05-history`, fusionnée dans `main` |
| Périmètre | route back `GET /api/files` + page front `/my-space` |

Conformément à la consigne du projet, l'IA générative n'a été utilisée pour développer qu'une seule user story. Le reste de l'application a été développé sans délégation de code à l'IA.

## 2. Méthode

1. **Branche dédiée** : le code de l'IA est isolé jusqu'à sa validation.
2. **Brief écrit**, comme un ticket pour un développeur junior : contexte technique, user story, périmètre (dont ce qu'il ne fallait pas faire), contraintes et format de livraison attendu. Le brief était accompagné du contrat OpenAPI, des fichiers existants et des maquettes.
3. **Génération dans une session séparée**, qui ne connaissait du projet que ce qui lui était fourni.
4. **Commit brut** : le code livré a été commité tel quel, avant toute correction (`feat(ai): ...`).
5. **Revue avec une grille de critères fixée à l'avance** : compilation, conformité fonctionnelle, sécurité, architecture et conventions, qualité du code, fidélité à la maquette, accessibilité, tests.
6. **Une correction par commit** (`fix: ...`), puis fusion dans `main` avec un commit de fusion (`--no-ff`), pour que le début et la fin du travail de l'IA restent visibles dans l'historique.

## 3. Ce que l'IA a livré

8 fichiers : 5 modifiés (`SharedFileRepository`, `FileService`, `FileController`, `file.service.ts`, `app.routes.ts`) et 3 créés (`my-space.ts`, `my-space.html`, `my-space.scss`), ainsi qu'une liste de ses hypothèses.

## 4. Points positifs

- **Sécurité** : le propriétaire est identifié uniquement par le token JWT (`authentication.getName()`), jamais par un paramètre transmis par le client. Un utilisateur ne peut pas obtenir les fichiers d'un autre.
- **Back** : requête dérivée Spring Data qui filtre et trie en base, transaction en lecture seule, réutilisation de la méthode `toResponse` existante. Le code de l'upload, présent dans le même fichier, est resté inchangé.
- **Front** : filtres calculés localement avec un `computed`, sans nouvel appel à l'API ; gestion des états chargement, liste vide et erreur, avec un bouton « Réessayer ».
- **Accessibilité** : état des filtres annoncé (`aria-pressed`), zone `role="status"` annonçant le nombre de fichiers, `aria-label` explicite sur chaque bouton « Accéder », retour du focus à la fermeture du menu mobile.
- **Transparence** : la liste d'hypothèses fournie par l'IA a permis de remonter directement à la cause de plusieurs défauts.

## 5. Constats et corrections

| # | Constat | Gravité | Origine | Correction (commit) |
|---|---|---|---|---|
| 1 | Chemins d'import inventés (`file.utils`, `error.utils`) | bloquant | IA | `fix(files): correct utility import paths in my space page` |
| 2 | Référence de template `#menuToggle` absente | bloquant | intégration (la livraison exigeait une retouche manuelle séparée) | `fix(files): add missing menu toggle reference for keyboard focus` |
| 3 | Signature de `getErrorMessage` inventée (2 arguments au lieu d'un) | bloquant | IA | `fix(files): align error message call with existing utility signature` |
| 4 | Page encastrée dans le header et le footer globaux : logo en double, page non plein écran | majeur | brief incomplet (`app.html` non fourni) | `fix(files): render my space as a full page layout with a single main landmark` |
| 5 | Deux zones `<main>` imbriquées (RGAA) | majeur | brief incomplet | même commit que le n°4 |
| 6 | Aucun test fourni | majeur | brief incomplet | traité dans la phase qualité |
| 7 | Fonds gris et blancs au lieu des tons de la maquette | mineur | IA | `fix(files): align my space page with conventions and mockup` |
| 8 | « Expire dans N heures » au lieu de « Expire demain » | mineur | IA | même commit |
| 9 | Utilisateur absent de la barre mobile | mineur | IA | même commit |
| 10 | Conventions : `font-weight: 600` non chargé, `.sr-only` local, `standalone: true` inutile, membres publics | mineur | IA | même commit |

Les constats 7 à 10 ont été corrigés dans un seul commit, après une erreur de manipulation lors de l'intégration des corrections. Leur détail figure dans le corps du commit.

## 6. Écarts acceptés

| Écart | Justification |
|---|---|
| Filtre sélectionné en texte foncé au lieu du blanc de la maquette | le blanc sur le corail donne un contraste de 3:1, sous le minimum WCAG AA de 4,5:1 |
| Bouton « Accéder » en mobile au lieu du menu « ⋮ » | une seule action existe pour l'instant ; le menu aura du sens avec la suppression (US06) |
| « Ajouter des fichiers » et « Déconnexion » dans le menu mobile | la maquette mobile ne précise pas leur emplacement |
| Menu mobile dépliable au lieu d'un panneau superposé | un panneau modal accessible imposerait un piège de focus, le blocage du défilement et un bouton de fermeture dédié ; choix justifié par l'IA elle-même |
| `ChangeDetectionStrategy.OnPush` | écart aux conventions du projet, mais bonne pratique de performance avec les signaux |

## 7. Enseignements

**Sur le code généré.** Les trois défauts bloquants ont la même racine : quand une information manque, l'IA la remplace par une supposition plausible (un nom de fichier, une signature de fonction) au lieu de signaler son absence. Le code produit est cohérent avec lui-même, mais pas forcément avec le projet. La compilation dans le projet réel est donc le premier contrôle indispensable.

**Sur le brief.** La moitié des constats majeurs vient de ce qui manquait dans la consigne. Pour une prochaine délégation :
- fournir le **chemin complet** de chaque fichier, et pas seulement son contenu ;
- fournir les **fichiers de structure** de l'application (`app.html`, `app.scss`), qui conditionnent la mise en page ;
- exiger des **fichiers finaux complets**, sans modification à appliquer séparément ;
- demander explicitement des **tests**, avec leur périmètre ;
- demander à l'IA de **signaler** ce qu'elle ne trouve pas, au lieu de le supposer.

**Sur la supervision.** L'IA a été efficace sur la structure, la sécurité et l'accessibilité, mais aucun de ses fichiers n'était utilisable sans revue. Elle accélère la production ; elle ne remplace ni la vérification dans le projet réel, ni la comparaison avec la maquette, ni le jugement sur les écarts.

## 8. Conclusion

L'US05 est livrée et conforme : la route et la page répondent à la user story, la sécurité est correcte, et la page respecte la maquette, aux écarts justifiés près. Sur 10 constats, 9 ont été corrigés ; le dernier (l'absence de tests) est traité dans la phase qualité du projet.