# **US05 — Historique des fichiers | DataShare**

L'implémentation repose sur les services, DTO, mapper et styles déjà présents dans le projet. Elle ne nécessite aucune nouvelle dépendance, aucune modification du modèle de données et aucune migration PostgreSQL, sous réserve que les champs utilisés existent déjà dans l'entité `SharedFile`.

Côté back-end, le filtrage par propriétaire et le tri chronologique sont directement effectués par Spring Data JPA. Côté front-end, les fichiers sont récupérés à l'ouverture de la page, puis filtrés localement à l'aide des signaux Angular, sans multiplier les appels à l'API.

## **1. Arborescence des fichiers**

Au total, **8 fichiers sont concernés : 5 modifications et 3 créations.**

**backend/src/main/java/com/openclassrooms/datashare/**

controller/

FileController.java

Modifié

service/

FileService.java

Modifié

repository/

SharedFileRepository.java

Modifié

**frontend/src/app/**

app.routes.ts

Modifié

core/services/

file.service.ts

Modifié

pages/my-space/

my-space.ts

Créé

my-space.html

Créé

my-space.scss

Créé

Les chemins sont exprimés relativement à la racine du dépôt. Les répertoires `backend`, `frontend` et `core` sont supposés, car l'arborescence complète n'a pas été fournie.

# **2. Back-end — Spring Boot**

## **2.1. SharedFileRepository.java**

**Fichier modifié**

`backend/src/main/java/com/openclassrooms/datashare/repository/SharedFileRepository.java`

Ajout d'une méthode de recherche dérivée Spring Data JPA permettant de récupérer uniquement les fichiers associés à l'adresse email de l'utilisateur connecté, triés par date de création décroissante. L'identifiant sert de second critère de tri en cas de dates identiques.

```java
package com.openclassrooms.datashare.repository;

import com.openclassrooms.datashare.entity.SharedFile;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedFileRepository extends JpaRepository<SharedFile, Long> {

    Optional<SharedFile> findByDownloadToken(String downloadToken);

    List<SharedFile> findAllByOwner_EmailOrderByCreatedAtDescIdDesc(String ownerEmail);
}
```

## **2.2. FileService.java**

**Fichier modifié**

`backend/src/main/java/com/openclassrooms/datashare/service/FileService.java`

Ajout de la méthode `getFiles`, avec une transaction en lecture seule et réutilisation de la méthode privée `toResponse`.

La logique de téléversement existante reste inchangée.

```java
package com.openclassrooms.datashare.service;

import com.openclassrooms.datashare.config.UploadProperties;
import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.entity.User;
import com.openclassrooms.datashare.exception.ApiException;
import com.openclassrooms.datashare.exception.EmptyFileException;
import com.openclassrooms.datashare.exception.FileTooLargeException;
import com.openclassrooms.datashare.exception.ForbiddenFileTypeException;
import com.openclassrooms.datashare.exception.InvalidExpirationException;
import com.openclassrooms.datashare.mapper.FileMapper;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import com.openclassrooms.datashare.repository.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileService {

    private static final int MIN_EXPIRATION_DAYS = 1;
    private static final int MAX_EXPIRATION_DAYS = 7;
    private static final int TOKEN_BYTES = 32;
    private static final int MAX_NAME_LENGTH = 255;

    private final SecureRandom secureRandom = new SecureRandom();
    private final SharedFileRepository fileRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;
    private final FileMapper fileMapper;
    private final UploadProperties uploadProperties;
    private final String frontendUrl;

    public FileService(SharedFileRepository fileRepository,
                       UserRepository userRepository,
                       StorageService storageService,
                       FileMapper fileMapper,
                       UploadProperties uploadProperties,
                       @Value("${app.frontend-url}") String frontendUrl) {
        this.fileRepository = fileRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;
        this.fileMapper = fileMapper;
        this.uploadProperties = uploadProperties;
        this.frontendUrl = frontendUrl;
    }

    @Transactional(readOnly = true)
    public List<FileResponse> getFiles(String ownerEmail) {
        return fileRepository.findAllByOwner_EmailOrderByCreatedAtDescIdDesc(ownerEmail)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public FileResponse upload(MultipartFile file, int expirationDays, String ownerEmail) {
        validateFile(file);
        validateExpiration(expirationDays);
        User owner = userRepository.findByEmail(ownerEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Authentification requise"));

        SharedFile sharedFile = new SharedFile();
        sharedFile.setOriginalName(cleanName(file.getOriginalFilename()));
        sharedFile.setStoredName(UUID.randomUUID().toString());
        sharedFile.setSize(file.getSize());
        sharedFile.setMimeType(file.getContentType());
        sharedFile.setDownloadToken(generateToken());
        sharedFile.setExpiresAt(Instant.now().plus(expirationDays, ChronoUnit.DAYS));
        sharedFile.setOwner(owner);

        try (InputStream content = file.getInputStream()) {
            storageService.save(content, sharedFile.getStoredName());
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le fichier n'a pas pu être lu");
        }

        try {
            return toResponse(fileRepository.save(sharedFile));
        } catch (RuntimeException ex) {
            storageService.delete(sharedFile.getStoredName());
            throw ex;
        }
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new EmptyFileException();
        }
        if (file.getSize() > uploadProperties.maxSize().toBytes()) {
            throw new FileTooLargeException();
        }
        String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());
        if (extension != null && uploadProperties.forbiddenExtensions().contains(extension.toLowerCase(Locale.ROOT))) {
            throw new ForbiddenFileTypeException();
        }
    }

    private void validateExpiration(int expirationDays) {
        if (expirationDays < MIN_EXPIRATION_DAYS || expirationDays > MAX_EXPIRATION_DAYS) {
            throw new InvalidExpirationException();
        }
    }

    private String cleanName(String originalFilename) {
        String name = StringUtils.getFilename(StringUtils.cleanPath(originalFilename == null ? "" : originalFilename));
        if (!StringUtils.hasText(name)) {
            return "fichier";
        }
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name;
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private FileResponse toResponse(SharedFile file) {
        String status = file.getExpiresAt().isAfter(Instant.now()) ? "ACTIVE" : "EXPIRED";
        String downloadUrl = frontendUrl + "/download/" + file.getDownloadToken();
        return fileMapper.toResponse(file, downloadUrl, status, file.getPasswordHash() != null);
    }
}
```

## **2.3. FileController.java**

**Fichier modifié**

`backend/src/main/java/com/openclassrooms/datashare/controller/FileController.java`

Ajout du endpoint `GET /api/files`. L'identité du propriétaire provient exclusivement du contexte d'authentification Spring Security et non d'un paramètre transmis par le client.

```java
package com.openclassrooms.datashare.controller;

import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.service.FileService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @GetMapping
    public ResponseEntity<List<FileResponse>> getFiles(Authentication authentication) {
        return ResponseEntity.ok(fileService.getFiles(authentication.getName()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileResponse> upload(@RequestParam(value = "file", required = false) MultipartFile file,
                                               @RequestParam(defaultValue = "7") int expirationDays,
                                               Authentication authentication) {
        FileResponse response = fileService.upload(file, expirationDays, authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
```

### **Fonctionnement du endpoint**

| Situation                                   | Réponse HTTP                         |
| ------------------------------------------- | ------------------------------------ |
| JWT valide et fichiers existants            | `200 OK` + tableau de `FileResponse` |
| JWT valide et aucun fichier                 | `200 OK` + `[]`                      |
| JWT absent, invalide ou expiré              | `401 Unauthorized`                   |
| Fichiers appartenant à un autre utilisateur | Exclus des résultats                 |

La protection JWT repose sur la configuration Spring Security existante. Celle-ci n'ayant pas été fournie, il faudra vérifier qu'elle protège également la méthode GET sur `/api/files` et pas uniquement la méthode POST.

Les fichiers `FileResponse.java` et `FileMapper.java` ne nécessitent aucune modification.

# **3. Front-end — Angular**

## **3.1. file.service.ts**

**Fichier modifié**

`frontend/src/app/core/services/file.service.ts`

Ajout de la méthode `getFiles()` qui retourne un observable contenant le tableau des fichiers de l'utilisateur connecté.

```typescript
import { HttpClient, HttpEvent } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { FileResponse } from '../models/file.model';

@Injectable({ providedIn: 'root' })
export class FileService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiUrl}/files`;

  getFiles(): Observable<FileResponse[]> {
    return this.http.get<FileResponse[]>(this.apiUrl);
  }

  upload(file: File, expirationDays: number): Observable<HttpEvent<FileResponse>> {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('expirationDays', String(expirationDays));
    return this.http.post<FileResponse>(this.apiUrl, formData, {
      reportProgress: true,
      observe: 'events'
    });
  }
}
```

## **3.2. app.routes.ts**

**Fichier modifié**

`frontend/src/app/app.routes.ts`

Ajout de la route `/my-space`, protégée par `authGuard`, avec chargement différé du composant standalone.

```typescript
import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';

export const routes: Routes = [
  {
    path: '',
    title: 'Partager un fichier - DataShare',
    loadComponent: () => import('./pages/upload/upload').then(m => m.Upload)
  },
  {
    path: 'login',
    title: 'Connexion - DataShare',
    loadComponent: () => import('./pages/login/login').then(m => m.Login)
  },
  {
    path: 'register',
    title: 'Créer un compte - DataShare',
    loadComponent: () => import('./pages/register/register').then(m => m.Register)
  },
  {
    path: 'my-space',
    title: 'Mon espace - DataShare',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/my-space/my-space').then(m => m.MySpace)
  },
  {
    path: 'download/:token',
    title: 'Télécharger un fichier - DataShare',
    loadComponent: () => import('./pages/download/download').then(m => m.Download)
  }
];
```

## **3.3. my-space.ts**

**Fichier créé**

`frontend/src/app/pages/my-space/my-space.ts`

Le composant utilise les signaux Angular pour gérer les fichiers, le filtre sélectionné, le chargement, les erreurs et l'ouverture du menu mobile.

Le signal calculé `filteredFiles` permet de filtrer les fichiers sans effectuer de nouvelle requête HTTP. La souscription est automatiquement interrompue lorsque le composant est détruit.

```typescript
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { FileResponse, FileStatus } from '../../core/models/file.model';
import { AuthService } from '../../core/services/auth.service';
import { FileService } from '../../core/services/file.service';
import { formatFileSize } from '../../core/utils/file.utils';
import { getErrorMessage } from '../../core/utils/error.utils';

type FileFilter = 'ALL' | FileStatus;

@Component({
  selector: 'app-my-space',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './my-space.html',
  styleUrl: './my-space.scss',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class MySpace implements OnInit {
  private readonly fileService = inject(FileService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly files = signal<FileResponse[]>([]);
  readonly selectedFilter = signal<FileFilter>('ALL');
  readonly loading = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly menuOpen = signal(false);

  readonly formatFileSize = formatFileSize;

  readonly filters: { value: FileFilter; label: string }[] = [
    { value: 'ALL', label: 'Tous' },
    { value: 'ACTIVE', label: 'Actifs' },
    { value: 'EXPIRED', label: 'Expiré' }
  ];

  readonly filteredFiles = computed(() => {
    const filter = this.selectedFilter();
    const files = this.files();

    return filter === 'ALL'
      ? files
      : files.filter(file => file.status === filter);
  });

  readonly emptyMessage = computed(() => {
    if (this.files().length === 0) {
      return "Tu n'as encore partagé aucun fichier.";
    }

    return this.selectedFilter() === 'ACTIVE'
      ? "Tu n'as aucun fichier actif."
      : "Tu n'as aucun fichier expiré.";
  });

  private readonly expirationDateFormatter = new Intl.DateTimeFormat('fr-FR', {
    dateStyle: 'long',
    timeStyle: 'short'
  });

  ngOnInit(): void {
    this.loadFiles();
  }

  loadFiles(): void {
    if (this.loading()) {
      return;
    }

    this.loading.set(true);
    this.errorMessage.set(null);

    this.fileService.getFiles()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false))
      )
      .subscribe({
        next: files => this.files.set(files),
        error: error => {
          this.files.set([]);
          this.errorMessage.set(
            getErrorMessage(error, "Impossible de récupérer tes fichiers.")
          );
        }
      });
  }

  selectFilter(filter: FileFilter): void {
    this.selectedFilter.set(filter);
  }

  toggleMenu(): void {
    this.menuOpen.update(open => !open);
  }

  closeMenu(): void {
    this.menuOpen.set(false);
  }

  logout(): void {
    this.authService.logout();
    void this.router.navigate(['/login']);
  }

  expirationLabel(file: FileResponse): string {
    if (file.status === 'EXPIRED') {
      return 'Expiré';
    }

    const remaining = new Date(file.expiresAt).getTime() - Date.now();
    const hour = 60 * 60 * 1000;
    const day = 24 * hour;

    if (remaining <= 0) {
      return 'Expiration atteinte';
    }

    if (remaining < hour) {
      return 'Expire dans moins d’une heure';
    }

    if (remaining < day) {
      const hours = Math.ceil(remaining / hour);
      return `Expire dans ${hours} ${hours === 1 ? 'heure' : 'heures'}`;
    }

    const days = Math.ceil(remaining / day);

    return `Expire dans ${days} ${days === 1 ? 'jour' : 'jours'}`;
  }

  expirationDate(file: FileResponse): string {
    return this.expirationDateFormatter.format(new Date(file.expiresAt));
  }
}
```

## **3.4. my-space.html**

**Fichier créé**

`frontend/src/app/pages/my-space/my-space.html`

Le template reprend la structure des maquettes :

- Navigation latérale sur desktop.
- Menu dépliable sur mobile.
- Barre supérieure avec les actions de navigation.
- Filtres visuellement distincts et accessibles au clavier.
- Liste des fichiers avec leur taille, leur protection et leur expiration.
- États de chargement, d'erreur et de liste vide.
- Aucun bouton de suppression.

Les icônes sont directement intégrées en SVG, conformément au template `upload` fourni.

```html
<div class="space-layout">
  <aside class="sidebar" aria-label="Navigation de mon espace">
    <a routerLink="/" class="brand" aria-label="DataShare, accueil">
      DataShare
    </a>

    <nav class="sidebar-nav" aria-label="Navigation principale">
      <a routerLink="/my-space" class="nav-link" aria-current="page">
        Mes fichiers
      </a>
    </nav>

    <footer class="sidebar-footer">
      Copyright DataShare® 2025
    </footer>
  </aside>

  <div class="space-content">
    <header class="topbar">
      <button
        type="button"
        class="menu-button"
        aria-controls="mobile-navigation"
        [attr.aria-expanded]="menuOpen()"
        [attr.aria-label]="menuOpen() ? 'Fermer le menu' : 'Ouvrir le menu'"
        (click)="toggleMenu()"
        (keydown.escape)="closeMenu()"
      >
        @if (menuOpen()) {
          <svg
            class="icon"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            aria-hidden="true"
          >
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        } @else {
          <svg
            class="icon"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            aria-hidden="true"
          >
            <path d="M4 6h16M4 12h16M4 18h16" />
          </svg>
        }
      </button>

      <a routerLink="/" class="mobile-brand" aria-label="DataShare, accueil">
        DataShare
      </a>

      <div class="header-actions">
        <a routerLink="/" class="btn-dark">
          Ajouter des fichiers
        </a>

        <button type="button" class="logout-button link" (click)="logout()">
          <svg
            class="icon"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <path d="M10 17l5-5-5-5M15 12H3M14 3h5a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-5" />
          </svg>
          Déconnexion
        </button>
      </div>
    </header>

    <nav
      id="mobile-navigation"
      class="mobile-nav"
      aria-label="Navigation mobile"
      [hidden]="!menuOpen()"
      (keydown.escape)="closeMenu(); menuToggle.focus()"
    >
      <a routerLink="/my-space" class="nav-link" aria-current="page" (click)="closeMenu()">
        Mes fichiers
      </a>

      <a routerLink="/" class="btn-dark" (click)="closeMenu()">
        Ajouter des fichiers
      </a>

      <button type="button" class="logout-button link" (click)="logout()">
        <svg
          class="icon"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
          aria-hidden="true"
        >
          <path d="M10 17l5-5-5-5M15 12H3M14 3h5a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-5" />
        </svg>
        Déconnexion
      </button>

      <p class="sidebar-footer">Copyright DataShare® 2025</p>
    </nav>

    <main class="files-content" aria-labelledby="files-title">
      <h1 id="files-title">Mes fichiers</h1>

      <div class="filters" role="group" aria-label="Filtrer les fichiers">
        @for (filter of filters; track filter.value) {
          <button
            type="button"
            class="filter-button"
            [class.selected]="selectedFilter() === filter.value"
            [attr.aria-pressed]="selectedFilter() === filter.value"
            (click)="selectFilter(filter.value)"
          >
            {{ filter.label }}
          </button>
        }
      </div>

      <p class="sr-only" role="status" aria-live="polite">
        @if (loading()) {
          Chargement des fichiers en cours.
        } @else if (!errorMessage()) {
          {{ filteredFiles().length }}
          {{ filteredFiles().length === 1 ? 'fichier affiché' : 'fichiers affichés' }}.
        }
      </p>

      <section
        class="files-results"
        aria-label="Historique des fichiers"
        [attr.aria-busy]="loading()"
      >
        @if (loading()) {
          <p class="callout callout-info">
            Chargement de tes fichiers...
          </p>
        } @else if (errorMessage(); as message) {
          <p class="callout callout-error" role="alert">
            {{ message }}
          </p>

          <div class="actions">
            <button type="button" class="btn-accent btn-inline" (click)="loadFiles()">
              Réessayer
            </button>
          </div>
        } @else if (filteredFiles().length === 0) {
          <div class="empty-state">
            <svg
              class="empty-icon"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.5"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" />
            </svg>

            <p>{{ emptyMessage() }}</p>

            @if (files().length === 0) {
              <a routerLink="/" class="btn-accent btn-inline">
                Ajouter des fichiers
              </a>
            } @else {
              <button
                type="button"
                class="btn-accent btn-inline"
                (click)="selectFilter('ALL')"
              >
                Voir tous les fichiers
              </button>
            }
          </div>
        } @else {
          <ul class="file-list">
            @for (file of filteredFiles(); track file.id) {
              <li class="file-row">
                <div class="file-info">
                  <svg
                    class="icon file-icon"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5" />
                  </svg>

                  <div class="file-meta">
                    <p class="file-name" [title]="file.originalName">
                      {{ file.originalName }}
                    </p>

                    <p class="file-size">
                      {{ formatFileSize(file.size) }}
                    </p>

                    <p
                      class="file-status"
                      [class.expired]="file.status === 'EXPIRED'"
                    >
                      <time
                        [attr.datetime]="file.expiresAt"
                        [title]="expirationDate(file)"
                      >
                        {{ expirationLabel(file) }}
                      </time>
                    </p>
                  </div>
                </div>

                <div class="file-actions">
                  @if (file.passwordProtected) {
                    <span
                      class="password-indicator"
                      role="img"
                      aria-label="Fichier protégé par un mot de passe"
                      title="Fichier protégé par un mot de passe"
                    >
                      <svg
                        class="icon"
                        viewBox="0 0 24 24"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="2"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                        aria-hidden="true"
                      >
                        <rect x="5" y="11" width="14" height="10" rx="2" />
                        <path d="M8 11V7a4 4 0 0 1 8 0v4M12 15v2" />
                      </svg>
                    </span>
                  }

                  @if (file.status === 'ACTIVE') {
                    <a
                      class="btn-outline access-button"
                      [href]="file.downloadUrl"
                      [attr.aria-label]="'Accéder au fichier ' + file.originalName"
                    >
                      Accéder
                      <svg
                        class="icon"
                        viewBox="0 0 24 24"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="2"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                        aria-hidden="true"
                      >
                        <path d="M5 12h14M13 6l6 6-6 6" />
                      </svg>
                    </a>
                  } @else {
                    <p class="expired-message">
                      Ce fichier a expiré, il n'est plus stocké chez nous
                    </p>
                  }
                </div>
              </li>
            }
          </ul>
        }
      </section>
    </main>
  </div>
</div>
```

**Point d'intégration important :** pour que le retour du focus clavier lors de la fermeture du menu mobile fonctionne, la référence de template `#menuToggle` doit être déclarée sur le premier bouton du header, celui portant la classe `menu-button`. Son ouverture complète doit donc être :

```html
<button
  #menuToggle
  type="button"
  class="menu-button"
  aria-controls="mobile-navigation"
  [attr.aria-expanded]="menuOpen()"
  [attr.aria-label]="menuOpen() ? 'Fermer le menu' : 'Ouvrir le menu'"
  (click)="toggleMenu()"
  (keydown.escape)="closeMenu()"
>
```

## **3.5. my-space.scss**

**Fichier créé**

`frontend/src/app/pages/my-space/my-space.scss`

Les couleurs, les bordures, les rayons et les composants génériques existants sont réutilisés. Les styles spécifiques à cette page restent encapsulés dans son composant.

Le filtre sélectionné reprend la couleur corail de la maquette, avec un texte sombre plutôt que blanc pour assurer un meilleur contraste.

```scss
:host {
  display: block;
  min-height: 100vh;
}

.space-layout {
  display: grid;
  grid-template-columns: 240px minmax(0, 1fr);
  min-height: 100vh;
  min-height: 100dvh;
  background: var(--color-surface);
}

.sidebar {
  position: sticky;
  top: 0;
  display: flex;
  flex-direction: column;
  gap: 32px;
  height: 100vh;
  height: 100dvh;
  padding: 24px 20px 16px;
  background: linear-gradient(
    170deg,
    var(--color-gradient-start),
    var(--color-gradient-end)
  );
}

.brand,
.mobile-brand {
  color: var(--color-title);
  font-size: 24px;
  font-weight: 700;
  line-height: 32px;
  text-decoration: none;
}

.sidebar-nav {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.nav-link {
  display: flex;
  align-items: center;
  min-height: 40px;
  padding: 8px 12px;
  color: var(--color-text);
  background: var(--color-accent-bg);
  border-radius: var(--radius-control);
  font-size: 14px;
  font-weight: 600;
  text-decoration: none;

  &:hover {
    text-decoration: underline;
  }
}

.sidebar-footer {
  margin-top: auto;
  color: var(--color-dark);
  font-size: 12px;
  line-height: 18px;
}

.space-content {
  min-width: 0;
}

.topbar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 16px;
  min-height: 64px;
  padding: 12px 24px;
  background: var(--color-accent-bg);
  border-bottom: 1px solid var(--color-border);
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 16px;
}

.header-actions .btn-dark {
  display: inline-flex;
  align-items: center;
  min-height: 36px;
}

.logout-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 36px;
  padding: 6px 8px;
  color: var(--color-accent-text);
  background: transparent;
  border: none;
  border-radius: var(--radius-control);
  font-family: inherit;
  font-size: 14px;
  cursor: pointer;

  &:hover {
    text-decoration: underline;
  }
}

.menu-button,
.mobile-brand,
.mobile-nav {
  display: none;
}

.files-content {
  padding: 24px;
}

.files-content h1 {
  font-size: 28px;
  line-height: 36px;
}

.filters {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 2px;
  max-width: 100%;
  margin-top: 20px;
  padding: 3px;
  background: var(--color-accent-bg);
  border: 1px solid var(--color-accent-border);
  border-radius: 24px;
}

.filter-button {
  min-width: 76px;
  min-height: 36px;
  padding: 6px 16px;
  color: var(--color-text);
  background: transparent;
  border: 1px solid transparent;
  border-radius: 20px;
  font-family: inherit;
  font-size: 14px;
  line-height: 20px;
  cursor: pointer;

  &:hover {
    background: var(--color-white);
  }

  &.selected {
    color: var(--color-title);
    background: var(--color-gradient-end);
    border-color: var(--color-dark);
    font-weight: 700;
  }
}

.files-results {
  margin-top: 24px;
}

.file-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.file-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-width: 0;
  padding: 12px 16px;
  background: var(--color-white);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-control);
}

.file-row .file-info {
  flex: 1;
  min-width: 0;
  margin-top: 0;
}

.file-icon {
  align-self: flex-start;
  width: 22px;
  height: 22px;
  margin-top: 3px;
}

.file-row .file-name {
  overflow: visible;
  overflow-wrap: anywhere;
  white-space: normal;
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
}

.file-row .file-size {
  margin-top: 4px;
  color: var(--color-dark);
}

.file-status {
  margin-top: 4px;
  color: var(--color-dark);
  font-size: 13px;
  line-height: 20px;

  &.expired {
    color: var(--color-error);
    font-weight: 600;
  }
}

.file-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  min-width: 0;
}

.password-indicator {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  color: var(--color-dark);
}

.access-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  gap: 6px;
  min-height: 36px;
  height: auto;
  padding: 6px 12px;
  text-decoration: none;

  &:hover {
    background: var(--color-accent-bg);
    text-decoration: underline;
  }

  .icon {
    width: 16px;
    height: 16px;
  }
}

.expired-message {
  max-width: 280px;
  color: var(--color-error);
  font-size: 13px;
  line-height: 20px;
  text-align: right;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 20px;
  padding: 48px 20px;
  background: var(--color-white);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
  text-align: center;
}

.empty-icon {
  width: 48px;
  height: 48px;
  color: var(--color-accent);
}

.empty-state .btn-accent {
  min-height: 40px;
  height: auto;
  padding: 8px 12px;
  text-decoration: none;
}

.files-results .callout {
  margin-top: 0;
}

.files-results .actions {
  justify-content: flex-start;
}

.files-results .actions .btn-accent {
  min-height: 40px;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
  border: 0;
}

@media (max-width: 767px) {
  .space-layout {
    display: block;
  }

  .sidebar,
  .header-actions {
    display: none;
  }

  .topbar {
    justify-content: flex-start;
    gap: 12px;
    min-height: 64px;
    padding: 8px 16px;
  }

  .menu-button {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
    width: 44px;
    height: 44px;
    padding: 8px;
    color: var(--color-text);
    background: transparent;
    border: none;
    border-radius: var(--radius-control);
    cursor: pointer;

    .icon {
      width: 24px;
      height: 24px;
    }
  }

  .mobile-brand {
    display: inline-block;
    font-size: 20px;
    line-height: 28px;
  }

  .mobile-nav:not([hidden]) {
    display: flex;
    flex-direction: column;
    align-items: stretch;
    gap: 16px;
    padding: 20px 16px;
    background: linear-gradient(
      170deg,
      var(--color-gradient-start),
      var(--color-gradient-end)
    );
  }

  .mobile-nav .nav-link,
  .mobile-nav .btn-dark,
  .mobile-nav .logout-button {
    min-height: 44px;
  }

  .mobile-nav .btn-dark {
    display: flex;
    align-items: center;
    justify-content: center;
  }

  .mobile-nav .logout-button {
    color: var(--color-title);
    background: var(--color-accent-bg);
  }

  .mobile-nav .sidebar-footer {
    margin-top: 8px;
    text-align: center;
  }

  .files-content {
    padding: 20px 16px;
  }

  .files-content h1 {
    font-size: 24px;
    line-height: 32px;
  }

  .filters {
    display: flex;
    margin-top: 16px;
  }

  .filter-button {
    flex: 1;
    min-width: 0;
    min-height: 44px;
    padding: 6px 12px;
  }

  .files-results {
    margin-top: 20px;
  }

  .file-row {
    flex-wrap: wrap;
    gap: 12px;
    padding: 12px;
  }

  .file-row .file-info {
    flex-basis: 100%;
  }

  .file-actions {
    flex: 1;
    flex-wrap: wrap;
    justify-content: flex-end;
  }

  .access-button {
    min-height: 44px;
  }

  .expired-message {
    flex: 1;
    max-width: none;
    text-align: left;
  }

  .empty-state {
    padding: 32px 16px;
  }

  .empty-state .btn-accent,
  .files-results .actions .btn-accent {
    min-height: 44px;
  }
}
```

# **4. Aperçu de l'interface**

Voici une représentation schématique du résultat attendu à partir des maquettes et des styles proposés. Il ne s'agit pas d'une capture de l'application exécutée.

Desktop — navigation latérale, filtres et historique des fichiers.

Mobile — historique

Mobile — menu ouvert

Le menu mobile a volontairement été conçu comme une navigation dépliable non modale plutôt qu'un panneau superposé, afin de simplifier la gestion du focus et de la navigation au clavier sans ajouter de dépendance.

# **5. Conformité au contrat OpenAPI**

Exemple de réponse de `GET /api/files` avec un fichier actif et un fichier expiré.

**Requête :**

```http
GET /api/files HTTP/1.1
Authorization: Bearer <JWT>
Accept: application/json
```

**Réponse :&#x20;**`200 OK`

```json
[
  {
    "id": 42,
    "originalName": "IMG_9210_123123.jpg",
    "size": 2516582,
    "downloadUrl": "http://localhost:4200/download/abc123",
    "passwordProtected": true,
    "status": "ACTIVE",
    "expiresAt": "2026-12-31T12:00:00Z",
    "createdAt": "2026-12-29T12:00:00Z"
  },
  {
    "id": 18,
    "originalName": "vacances_ardeche.mp4",
    "size": 130023424,
    "downloadUrl": "http://localhost:4200/download/def456",
    "passwordProtected": false,
    "status": "EXPIRED",
    "expiresAt": "2026-12-27T12:00:00Z",
    "createdAt": "2026-12-20T12:00:00Z"
  }
]
```

Les données ci-dessus sont fictives.

| Propriété OpenAPI   | Implémentation Java | Implémentation Angular |
| ------------------- | ------------------- | ---------------------- |
| `id`                | `Long`              | `number`               |
| `originalName`      | `String`            | `string`               |
| `size`              | `Long`              | `number`               |
| `downloadUrl`       | `String`            | `string`               |
| `passwordProtected` | `boolean`           | `boolean`              |
| `status`            | `String`            | `FileStatus`           |
| `expiresAt`         | `Instant`           | `string`               |
| `createdAt`         | `Instant`           | `string`               |

Le contrat existant est conservé sans ajout de propriété ni modification du format de réponse.

# **6. Recette fonctionnelle avant intégration**

Les scénarios suivants constituent une checklist de validation. Ils n'ont pas été exécutés, car le dépôt complet et son environnement d'exécution n'ont pas été fournis.

## **Checklist de recette**

0 / 29 vérifications effectuées

Réinitialiser

**Back-end et sécurité**

GET /api/files avec un JWT valide retourne 200.

GET /api/files sans JWT retourne 401.

Un JWT invalide ou expiré retourne 401.

Un utilisateur ne récupère jamais les fichiers d'un autre utilisateur.

Les fichiers sont triés du plus récent au plus ancien.

Un utilisateur sans fichier reçoit un tableau vide.

Le statut ACTIVE ou EXPIRED correspond à la date d'expiration.

La protection par mot de passe est correctement indiquée.

**Front-end**

Un utilisateur non connecté est redirigé vers /login.

Le filtre Tous affiche l'ensemble des fichiers.

Le filtre Actifs affiche uniquement les fichiers actifs.

Le filtre Expiré affiche uniquement les fichiers expirés.

Les noms et les tailles des fichiers sont affichés.

Le cadenas apparaît uniquement pour les fichiers protégés.

Le bouton Accéder ouvre le lien de partage.

Un fichier expiré affiche le message prévu et aucun bouton Accéder.

Le chargement est visible pendant la requête.

Une erreur HTTP affiche un message et permet de réessayer.

La liste vide affiche un message adapté.

La déconnexion redirige vers /login.

Ajouter des fichiers redirige vers /.

**Responsive et accessibilité**

La navigation desktop est visible et utilisable.

Le menu mobile s'ouvre et se ferme correctement.

Aucun débordement horizontal à 320 px.

Toutes les actions sont accessibles au clavier.

Le focus est visible sur les éléments interactifs.

Les filtres annoncent leur état aux lecteurs d'écran.

Les contrastes sont vérifiés avec un outil WCAG AA.

Aucun bouton Supprimer n'est présent.

# **7. Hypothèses et points à vérifier avant intégration**

| Élément                | Hypothèse retenue                                                                                                                                                               |
| ---------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Arborescence           | Le projet est organisé en `backend/` et `frontend/`, avec les services Angular dans `core/services/`.                                                                           |
| Entité `SharedFile`    | Les propriétés `owner`, `createdAt`, `id`, `expiresAt` et `passwordHash` existent déjà.                                                                                         |
| Entité `User`          | La propriété `email` existe et correspond à `authentication.getName()`.                                                                                                         |
| Spring Security        | La configuration JWT protège toutes les méthodes HTTP de `/api/files`. Ce point reste à vérifier impérativement.                                                                |
| Intercepteur Angular   | Un intercepteur HTTP existant ajoute automatiquement le JWT aux requêtes API.                                                                                                   |
| AuthService            | La méthode `logout()` existe, supprime les informations d'authentification et fonctionne de manière synchrone.                                                                  |
| Utilitaire de taille   | `formatFileSize` est exporté depuis `core/utils/file.utils.ts`.                                                                                                                 |
| Utilitaire d'erreur    | `getErrorMessage` est exporté depuis `core/utils/error.utils.ts` et accepte l'erreur HTTP ainsi qu'un message par défaut.                                                       |
| Layout global          | Aucun header ou conteneur global ne vient dupliquer ou contraindre la mise en page de `MySpace`.                                                                                |
| Accès depuis l'accueil | Le bouton « Mon espace » de l'accueil est supposé déjà relié à `/my-space`. Le composant responsable de ce bouton n'a pas été fourni.                                           |
| Expiration             | Le statut retourné par le back-end est la source de vérité. Il est recalculé à chaque récupération de l'historique, mais pas automatiquement pendant que la page reste ouverte. |
| Stockage               | Le mécanisme de nettoyage des fichiers expirés conserve leurs métadonnées en base de données. Sinon, leur historique ne pourra pas être affiché.                                |
| Lien de partage        | Le bouton « Accéder » ouvre le lien dans le même onglet.                                                                                                                        |
| Pagination             | Aucune pagination n'est ajoutée, conformément au contrat OpenAPI fourni.                                                                                                        |
| Profil utilisateur     | L'avatar et le nom visibles sur la maquette mobile ne sont pas implémentés, car ils ne figurent pas dans le périmètre fonctionnel et aucun service de profil n'a été fourni.    |
| Navigation mobile      | Le menu est dépliable plutôt que superposé à la page.                                                                                                                           |
| Accessibilité          | Les dispositions nécessaires sont intégrées, mais la conformité RGAA/WCAG AA complète reste à vérifier dans le navigateur.                                                      |

**Points bloquants potentiels :** les signatures réelles de `AuthService.logout()` et `getErrorMessage()`, les chemins des utilitaires, la configuration Spring Security et le layout global doivent être vérifiés avant intégration. Il faut également intégrer la référence `#menuToggle` indiquée dans la section du template.

L'implémentation couvre le périmètre fonctionnel demandé, sous réserve de ces hypothèses. Elle ne contient aucune nouvelle dépendance, aucun commentaire dans le code et aucune fonctionnalité de suppression. La compilation et les tests d'intégration restent à effectuer sur le dépôt réel.