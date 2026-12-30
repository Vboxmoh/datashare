import { HttpErrorResponse, HttpEventType } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { filter } from 'rxjs';
import { FileResponse } from '../../core/models/file.model';
import { AuthService } from '../../core/services/auth.service';
import { FileService } from '../../core/services/file.service';
import { formatFileSize } from '../../core/utils/file-size';
import { getErrorMessage } from '../../core/utils/http-error';

const MAX_FILE_SIZE = 1024 * 1024 * 1024;
const MIN_PASSWORD_LENGTH = 6;

interface ExpirationOption {
  days: number;
  label: string;
  phrase: string;
}

const EXPIRATION_OPTIONS: ExpirationOption[] = [
  { days: 1, label: 'Une journée', phrase: 'une journée' },
  { days: 2, label: 'Deux jours', phrase: 'deux jours' },
  { days: 3, label: 'Trois jours', phrase: 'trois jours' },
  { days: 4, label: 'Quatre jours', phrase: 'quatre jours' },
  { days: 5, label: 'Cinq jours', phrase: 'cinq jours' },
  { days: 6, label: 'Six jours', phrase: 'six jours' },
  { days: 7, label: 'Une semaine', phrase: 'une semaine' }
];

type UploadStep = 'idle' | 'form' | 'success';

@Component({
  selector: 'app-upload',
  templateUrl: './upload.html',
  styleUrl: './upload.scss'
})
export class Upload {
  private readonly authService = inject(AuthService);
  private readonly fileService = inject(FileService);
  private readonly router = inject(Router);

  protected readonly expirationOptions = EXPIRATION_OPTIONS;
  protected readonly formatFileSize = formatFileSize;
  protected readonly step = signal<UploadStep>('idle');
  protected readonly selectedFile = signal<File | null>(null);
  protected readonly expirationDays = signal(7);
  protected readonly password = signal('');
  protected readonly progress = signal<number | null>(null);
  protected readonly fileError = signal<string | null>(null);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly uploadedFile = signal<FileResponse | null>(null);
  protected readonly copied = signal(false);

  protected readonly passwordError = computed(() => {
    const value = this.password();
    return value.length > 0 && value.length < MIN_PASSWORD_LENGTH
      ? 'Le mot de passe doit contenir au moins 6 caractères'
      : null;
  });

  constructor() {
    this.router.events
      .pipe(
        filter(event => event instanceof NavigationEnd),
        takeUntilDestroyed()
      )
      .subscribe(() => this.reset());
  }

  protected startUpload(fileInput: HTMLInputElement): void {
    if (!this.authService.isAuthenticated()) {
      this.router.navigate(['/login']);
      return;
    }
    fileInput.click();
  }

  protected onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    input.value = '';
    if (!file) {
      return;
    }
    this.selectedFile.set(file);
    this.errorMessage.set(null);
    if (file.size > MAX_FILE_SIZE) {
      this.fileError.set('La taille des fichiers est limitée à 1 Go');
    } else if (file.size === 0) {
      this.fileError.set('Le fichier est vide');
    } else {
      this.fileError.set(null);
    }
    this.step.set('form');
  }

  protected onExpirationChange(event: Event): void {
    this.expirationDays.set(Number((event.target as HTMLSelectElement).value));
  }

  protected onPasswordInput(event: Event): void {
    this.password.set((event.target as HTMLInputElement).value);
  }

  protected submit(): void {
    const file = this.selectedFile();
    if (!file || this.fileError() || this.passwordError()) {
      return;
    }
    this.errorMessage.set(null);
    this.progress.set(0);
    this.fileService.upload(file, this.expirationDays(), this.password()).subscribe({
      next: event => {
        if (event.type === HttpEventType.UploadProgress && event.total) {
          this.progress.set(Math.round((100 * event.loaded) / event.total));
        } else if (event.type === HttpEventType.Response && event.body) {
          this.uploadedFile.set(event.body);
          this.progress.set(null);
          this.step.set('success');
        }
      },
      error: (error: HttpErrorResponse) => {
        this.errorMessage.set(getErrorMessage(error));
        this.progress.set(null);
      }
    });
  }

  protected expirationPhrase(): string {
    return EXPIRATION_OPTIONS.find(option => option.days === this.expirationDays())?.phrase ?? '';
  }

  protected copyLink(): void {
    const file = this.uploadedFile();
    if (!file) {
      return;
    }
    navigator.clipboard.writeText(file.downloadUrl).then(() => this.copied.set(true));
  }

  private reset(): void {
    this.step.set('idle');
    this.selectedFile.set(null);
    this.expirationDays.set(7);
    this.password.set('');
    this.progress.set(null);
    this.fileError.set(null);
    this.errorMessage.set(null);
    this.uploadedFile.set(null);
    this.copied.set(false);
  }
}