import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  computed,
  inject,
  signal,
  viewChild
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { FileResponse, FileStatus } from '../../core/models/file.model';
import { AuthService } from '../../core/services/auth.service';
import { FileService } from '../../core/services/file.service';
import { formatFileSize } from '../../core/utils/file-size';
import { getErrorMessage } from '../../core/utils/http-error';

const ONE_DAY_MS = 24 * 60 * 60 * 1000;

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
  private readonly deleteDialog = viewChild.required<ElementRef<HTMLDialogElement>>('deleteDialog');

  protected readonly files = signal<FileResponse[]>([]);
  protected readonly selectedFilter = signal<FileFilter>('ACTIVE');
  protected readonly loading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly menuOpen = signal(false);
  protected readonly email = this.authService.email;
  protected readonly openActionsId = signal<number | null>(null);
  protected readonly fileToDelete = signal<FileResponse | null>(null);
  protected readonly deleting = signal(false);
  protected readonly deleteError = signal<string | null>(null);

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

  private readonly sentDateFormatter = new Intl.DateTimeFormat('fr-FR', {
    dateStyle: 'long'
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
          this.errorMessage.set(getErrorMessage(error));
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

  protected toggleActions(fileId: number): void {
    this.openActionsId.update(openId => (openId === fileId ? null : fileId));
  }

  protected closeActions(): void {
    this.openActionsId.set(null);
  }

  protected askDelete(file: FileResponse): void {
    this.closeActions();
    this.fileToDelete.set(file);
    this.deleteError.set(null);
    this.deleteDialog().nativeElement.showModal();
  }

  protected cancelDelete(): void {
    this.deleteDialog().nativeElement.close();
  }

  protected onDialogClose(): void {
    this.fileToDelete.set(null);
    this.deleteError.set(null);
  }

  protected confirmDelete(): void {
    const file = this.fileToDelete();
    if (!file || this.deleting()) {
      return;
    }

    this.deleting.set(true);
    this.deleteError.set(null);

    this.fileService.deleteFile(file.id)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.deleting.set(false))
      )
      .subscribe({
        next: () => {
          this.files.update(files => files.filter(item => item.id !== file.id));
          this.deleteDialog().nativeElement.close();
        },
        error: error => this.deleteError.set(getErrorMessage(error))
      });
  }

  protected expirationLabel(file: FileResponse): string {
    if (file.status === 'EXPIRED') {
      return 'Expiré';
    }

    const days = Math.ceil((new Date(file.expiresAt).getTime() - Date.now()) / ONE_DAY_MS);

    return days <= 1 ? 'Expire demain' : `Expire dans ${days} jours`;
  }

  protected expirationDate(file: FileResponse): string {
    return this.expirationDateFormatter.format(new Date(file.expiresAt));
  }

  protected sentDate(file: FileResponse): string {
    return this.sentDateFormatter.format(new Date(file.createdAt));
  }
}