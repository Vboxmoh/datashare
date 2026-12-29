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
import { formatFileSize } from '../../core/utils/file-size';
import { getErrorMessage } from '../../core/utils/http-error';

type FileFilter = 'ALL' | FileStatus;

@Component({
  selector: 'app-my-space',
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

  protected readonly files = signal<FileResponse[]>([]);
  protected readonly selectedFilter = signal<FileFilter>('ALL');
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly menuOpen = signal(false);

  protected readonly formatFileSize = formatFileSize;

  protected readonly filters: { value: FileFilter; label: string }[] = [
    { value: 'ALL', label: 'Tous' },
    { value: 'ACTIVE', label: 'Actifs' },
    { value: 'EXPIRED', label: 'Expiré' }
  ];

  protected readonly filteredFiles = computed(() => {
    const filter = this.selectedFilter();
    const files = this.files();

    return filter === 'ALL'
      ? files
      : files.filter(file => file.status === filter);
  });

  protected readonly emptyMessage = computed(() => {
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

  protected loadFiles(): void {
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
            getErrorMessage(error)
          );
        }
      });
  }

  protected selectFilter(filter: FileFilter): void {
    this.selectedFilter.set(filter);
  }

  protected toggleMenu(): void {
    this.menuOpen.update(open => !open);
  }

  protected closeMenu(): void {
    this.menuOpen.set(false);
  }

  protected logout(): void {
    this.authService.logout();
    void this.router.navigate(['/login']);
  }

  protected expirationLabel(file: FileResponse): string {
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

  protected expirationDate(file: FileResponse): string {
    return this.expirationDateFormatter.format(new Date(file.expiresAt));
  }
}