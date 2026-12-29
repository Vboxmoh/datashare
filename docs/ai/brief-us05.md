Tu es développeur sur le projet DataShare, une application web de transfert de fichiers (type WeTransfer). Je te confie une user story complète, back et front. Je relirai ton code avant de l'intégrer.

CONTEXTE TECHNIQUE
- Back : Spring Boot 4.2, Java 21, Spring Data JPA, PostgreSQL, Spring Security avec JWT, Lombok, MapStruct.
- Front : Angular 22 (composants standalone, signaux, syntaxe @if / @for, inject()), SCSS.
- Architecture back en couches : controller -> service -> repository. Les DTO sont des records Java. Les entités ne sont jamais renvoyées directement par l'API.
- L'utilisateur connecté est identifié par son email : authentication.getName() dans les controllers.

USER STORY US05 - HISTORIQUE DES FICHIERS
En tant qu'utilisateur connecté, je veux voir la liste des fichiers que j'ai déposés, afin de retrouver leurs liens et de savoir lesquels ont expiré.

PÉRIMÈTRE BACK
- Route GET /api/files, protégée par JWT, conforme au contrat OpenAPI fourni.
- Elle renvoie uniquement les fichiers de l'utilisateur connecté, du plus récent au plus ancien, au format FileResponse.
- Réutilise la logique existante de FileService pour construire les FileResponse (lien de partage, statut ACTIVE/EXPIRED).

PÉRIMÈTRE FRONT
- Une page « Mon espace » à l'adresse /my-space, protégée par le guard existant, conforme aux maquettes jointes (desktop et mobile).
- Elle contient : une zone de navigation avec « Mes fichiers », un lien « Ajouter des fichiers » vers l'accueil (/) et un bouton « Déconnexion » qui déconnecte l'utilisateur et le renvoie vers /login ; un filtre Tous / Actifs / Expiré ; la liste des fichiers.
- Chaque fichier affiche son nom, sa taille, une icône de cadenas s'il est protégé par un mot de passe, et son état d'expiration. Un fichier actif a un bouton « Accéder » qui ouvre son lien de partage. Un fichier expiré affiche « Ce fichier a expiré, il n'est plus stocké chez nous ».
- Le bouton « Supprimer » visible sur la maquette fait partie d'une autre user story : ne l'implémente pas.
- Gère les états : chargement, liste vide, erreur.

CONTRAINTES
- Respecte les conventions et le style des fichiers fournis. Réutilise les classes CSS et les variables de styles.scss, ainsi que les utilitaires existants (formatFileSize, getErrorMessage).
- Aucune nouvelle dépendance.
- Aucun commentaire dans le code.
- Tous les textes affichés sont en français.
- Accessibilité (RGAA / WCAG AA) : labels, rôles ARIA adaptés, navigation au clavier, contrastes.
- Responsive : la page doit fonctionner en desktop et en mobile.

CE QUE J'ATTENDS EN RETOUR
Pour chaque fichier créé ou modifié : son chemin complet, puis son contenu complet. Termine par la liste des hypothèses que tu as faites.

FICHIERS EXISTANTS :
package com.openclassrooms.datashare.controller;

import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.service.FileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileResponse> upload(@RequestParam(value = "file", required = false) MultipartFile file,
                                               @RequestParam(defaultValue = "7") int expirationDays,
                                               Authentication authentication) {
        FileResponse response = fileService.upload(file, expirationDays, authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}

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

package com.openclassrooms.datashare.repository;

import com.openclassrooms.datashare.entity.SharedFile;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedFileRepository extends JpaRepository<SharedFile, Long> {

    Optional<SharedFile> findByDownloadToken(String downloadToken);
}

package com.openclassrooms.datashare.dto;

import java.time.Instant;

public record FileResponse(
        Long id,
        String originalName,
        Long size,
        String downloadUrl,
        boolean passwordProtected,
        String status,
        Instant expiresAt,
        Instant createdAt
) {
}

package com.openclassrooms.datashare.mapper;

import com.openclassrooms.datashare.dto.DownloadInfo;
import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.entity.SharedFile;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface FileMapper {

    FileResponse toResponse(SharedFile file, String downloadUrl, String status, boolean passwordProtected);

    DownloadInfo toDownloadInfo(SharedFile file, boolean passwordProtected);
}

export type FileStatus = 'ACTIVE' | 'EXPIRED';

export interface FileResponse {
  id: number;
  originalName: string;
  size: number;
  downloadUrl: string;
  passwordProtected: boolean;
  status: FileStatus;
  expiresAt: string;
  createdAt: string;
}

import { HttpClient, HttpEvent } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { FileResponse } from '../models/file.model';

@Injectable({ providedIn: 'root' })
export class FileService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiUrl}/files`;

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

import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth.service';

export const authGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);
  return authService.getToken() !== null ? true : router.createUrlTree(['/login']);
};

import { Routes } from '@angular/router';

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
    path: 'download/:token',
    title: 'Télécharger un fichier - DataShare',
    loadComponent: () => import('./pages/download/download').then(m => m.Download)
  }
];

const UNITS = ['o', 'Ko', 'Mo', 'Go'];

export function formatFileSize(bytes: number): string {
  let value = bytes;
  let unitIndex = 0;
  while (value >= 1024 && unitIndex < UNITS.length - 1) {
    value /= 1024;
    unitIndex++;
  }
  return `${value.toLocaleString('fr-FR', { maximumFractionDigits: 1 })} ${UNITS[unitIndex]}`;
}

:root {
  --color-gradient-start: #ffb88c;
  --color-gradient-end: #de6262;
  --color-white: #ffffff;
  --color-title: #000000;
  --color-text: #1e1e1e;
  --color-border: #e2e2e2;
  --color-placeholder: #767676;
  --color-accent: #a65a14;
  --color-accent-text: #9c5410;
  --color-accent-bg: #ffefe4;
  --color-accent-border: #edb894;
  --color-dark: #2c2c2c;
  --color-surface: #f6f5f4;
  --color-info-bg: #e2ecff;
  --color-info-border: #b9cdf7;
  --color-info-text: #2a3f72;
  --color-warning-bg: #fff5ed;
  --color-warning-border: #ecc9ac;
  --color-warning-text: #8f4f1c;
  --color-error-bg: #ffe2e2;
  --color-error-border: #e6a3a3;
  --color-error: #9c3333;
  --color-disabled-bg: #f1edeb;
  --color-disabled-text: #aea49b;

  --font-family: 'DM Sans', system-ui, sans-serif;
  --radius-card: 16px;
  --radius-control: 8px;
  --shadow-card: 0 4px 16px rgba(0, 0, 0, 0.12);
}

*,
*::before,
*::after {
  box-sizing: border-box;
}

body {
  margin: 0;
  min-height: 100vh;
  font-family: var(--font-family);
  font-size: 16px;
  line-height: 24px;
  color: var(--color-text);
  background: linear-gradient(170deg, var(--color-gradient-start), var(--color-gradient-end));
  background-attachment: fixed;
}

h1,
h2 {
  margin: 0;
  color: var(--color-title);
  font-weight: 700;
}

h2 {
  font-size: 28px;
  line-height: 40px;
  text-align: center;
}

p {
  margin: 0;
}

:focus-visible {
  outline: 3px solid var(--color-dark);
  outline-offset: 2px;
}

.card {
  width: 100%;
  max-width: 512px;
  padding: 24px 20px 20px;
  background: var(--color-white);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.field {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 16px;

  label {
    font-size: 16px;
    line-height: 24px;
  }

  input,
  select {
    height: 32px;
    padding: 0 12px;
    font-family: inherit;
    font-size: 16px;
    color: var(--color-text);
    background: var(--color-white);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-control);

    &::placeholder {
      color: var(--color-placeholder);
    }
  }
}

.field input[aria-invalid='true'] {
  border-color: var(--color-error);
}

.field-error {
  font-size: 14px;
  line-height: 16px;
  color: var(--color-error);
}

.btn-accent {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 32px;
  padding: 0 12px;
  font-family: inherit;
  font-size: 16px;
  color: var(--color-accent-text);
  background: var(--color-accent-bg);
  border: 1px solid var(--color-accent-border);
  border-radius: var(--radius-control);
  cursor: pointer;

  &:disabled {
    color: var(--color-disabled-text);
    background: var(--color-disabled-bg);
    border-color: var(--color-disabled-bg);
    cursor: not-allowed;
  }
}

.btn-inline {
  width: auto;
}

.btn-outline {
  height: 28px;
  padding: 0 10px;
  font-family: inherit;
  font-size: 14px;
  color: var(--color-accent-text);
  background: var(--color-white);
  border: 1px solid var(--color-accent-border);
  border-radius: var(--radius-control);
  cursor: pointer;

  &:disabled {
    cursor: not-allowed;
    opacity: 0.6;
  }
}

.btn-dark {
  display: inline-block;
  padding: 6px 10px;
  font-size: 14px;
  line-height: 20px;
  color: var(--color-white);
  text-decoration: none;
  background: var(--color-dark);
  border: none;
  border-radius: var(--radius-control);
  cursor: pointer;
}

.link {
  color: var(--color-accent);
  text-decoration: none;

  &:hover {
    text-decoration: underline;
  }
}

.switch {
  margin: 24px 0 16px;
  font-size: 16px;
  text-align: center;
}

.actions {
  display: flex;
  justify-content: center;
  margin-top: 20px;
}

.icon {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
}

.callout {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 16px 0 0;
  padding: 6px 10px;
  font-size: 14px;
  line-height: 20px;
  border: 1px solid;
  border-radius: var(--radius-control);

  .icon {
    width: 16px;
    height: 16px;
  }
}

.file-info {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}

.file-meta {
  flex: 1;
  min-width: 0;
}

.file-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-size {
  font-size: 14px;
  line-height: 16px;
}

.callout-info {
  color: var(--color-info-text);
  background: var(--color-info-bg);
  border-color: var(--color-info-border);
}

.callout-warning {
  color: var(--color-warning-text);
  background: var(--color-warning-bg);
  border-color: var(--color-warning-border);
}

.callout-error,
.error-message {
  color: var(--color-error);
  background: var(--color-error-bg);
  border-color: var(--color-error-border);
}

.error-message {
  margin: 16px 0 0;
  padding: 6px 10px;
  font-size: 14px;
  line-height: 20px;
  border: 1px solid var(--color-error-border);
  border-radius: var(--radius-control);
}

<input #fileInput type="file" hidden (change)="onFileSelected($event)" />

@switch (step()) {
  @case ('idle') {
    <section class="share">
      <h1 class="share-title">Tu veux partager un fichier ?</h1>
      <button type="button" class="share-button" aria-label="Choisir un fichier à partager" (click)="startUpload(fileInput)">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M12 15V4M7 9l5-5 5 5M5 20h14" />
        </svg>
      </button>
    </section>
  }

  @case ('form') {
    <section class="card" aria-labelledby="upload-title">
      <h2 id="upload-title">Ajouter un fichier</h2>

      @if (selectedFile(); as file) {
        <div class="file-info">
          <svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true">
            <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5" />
          </svg>
          <div class="file-meta">
            <p class="file-name" [title]="file.name">{{ file.name }}</p>
            <p class="file-size">{{ formatFileSize(file.size) }}</p>
          </div>
          <button type="button" class="btn-outline" (click)="fileInput.click()" [disabled]="progress() !== null">Changer</button>
        </div>
      }

      <div class="field">
        <label for="expiration">Expiration</label>
        <select id="expiration" (change)="onExpirationChange($event)" [disabled]="progress() !== null">
          @for (option of expirationOptions; track option.days) {
            <option [value]="option.days" [selected]="option.days === expirationDays()">{{ option.label }}</option>
          }
        </select>
      </div>

      @if (fileError() ?? errorMessage(); as message) {
        <p class="callout callout-error" role="alert">{{ message }}</p>
      }

      @if (progress() !== null) {
        <div class="progress">
          <label for="upload-progress">Téléversement... {{ progress() }} %</label>
          <progress id="upload-progress" max="100" [value]="progress()"></progress>
        </div>
      }

      <div class="actions">
        <button type="button" class="btn-accent btn-inline" (click)="submit()" [disabled]="progress() !== null || fileError() !== null">
          <svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M12 15V4M7 9l5-5 5 5M5 20h14" />
          </svg>
          Téléverser
        </button>
      </div>
    </section>
  }

  @case ('success') {
    @if (uploadedFile(); as file) {
      <section class="card" aria-labelledby="success-title">
        <h2 id="success-title">Ajouter un fichier</h2>

        <div class="file-info">
          <svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true">
            <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5" />
          </svg>
          <div class="file-meta">
            <p class="file-name" [title]="file.originalName">{{ file.originalName }}</p>
            <p class="file-size">{{ formatFileSize(file.size) }}</p>
          </div>
        </div>

        <p class="success-text">Félicitations, ton fichier sera conservé chez nous pendant {{ expirationPhrase() }} !</p>

        <div class="link-box">
          <a [href]="file.downloadUrl" class="link">{{ file.downloadUrl }}</a>
        </div>

        <div class="actions">
          <button type="button" class="btn-accent btn-inline" (click)="copyLink()">
            <svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true">
              <rect x="9" y="9" width="11" height="11" rx="2" />
              <path d="M5 15V5a2 2 0 0 1 2-2h10" />
            </svg>
            Copier le lien
          </button>
        </div>
        <p class="copy-feedback" aria-live="polite">{{ copied() ? 'Lien copié !' : '' }}</p>
      </section>
    }
  }
}

    get:
      tags: [Fichiers]
      summary: Lister mes fichiers
      responses:
        '200':
          description: Historique des fichiers de l'utilisateur connecté
          content:
            application/json:
              schema:
                type: array
                items:
                  $ref: '#/components/schemas/FileResponse'
        '401':
          $ref: '#/components/responses/Unauthorized'

    FileResponse:
      type: object
      properties:
        id:
          type: integer
          format: int64
        originalName:
          type: string
        size:
          type: integer
          format: int64
        downloadUrl:
          type: string
        passwordProtected:
          type: boolean
        status:
          type: string
          enum: [ACTIVE, EXPIRED]
        expiresAt:
          type: string
          format: date-time
        createdAt:
          type: string
          format: date-time