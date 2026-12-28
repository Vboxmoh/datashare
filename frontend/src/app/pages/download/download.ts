import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { DownloadInfo } from '../../core/models/download.model';
import { DownloadService } from '../../core/services/download.service';
import { formatFileSize } from '../../core/utils/file-size';
import { getErrorMessage } from '../../core/utils/http-error';

const ONE_DAY_MS = 24 * 60 * 60 * 1000;

@Component({
  selector: 'app-download',
  templateUrl: './download.html'
})
export class Download {
  private readonly downloadService = inject(DownloadService);
  private readonly token = inject(ActivatedRoute).snapshot.paramMap.get('token') ?? '';

  protected readonly formatFileSize = formatFileSize;
  protected readonly loading = signal(true);
  protected readonly downloading = signal(false);
  protected readonly info = signal<DownloadInfo | null>(null);
  protected readonly errorMessage = signal<string | null>(null);

  constructor() {
    this.loadInfo();
  }

  protected daysLeft(expiresAt: string): number {
    return Math.ceil((new Date(expiresAt).getTime() - Date.now()) / ONE_DAY_MS);
  }

  protected download(): void {
    const file = this.info();
    if (!file) {
      return;
    }
    this.downloading.set(true);
    this.downloadService.download(this.token).subscribe({
      next: blob => {
        this.saveBlob(blob, file.originalName);
        this.downloading.set(false);
      },
      error: () => {
        this.downloading.set(false);
        this.loadInfo();
      }
    });
  }

  private loadInfo(): void {
    this.loading.set(true);
    this.downloadService.getInfo(this.token).subscribe({
      next: info => {
        this.info.set(info);
        this.errorMessage.set(null);
        this.loading.set(false);
      },
      error: (error: HttpErrorResponse) => {
        this.info.set(null);
        this.errorMessage.set(getErrorMessage(error));
        this.loading.set(false);
      }
    });
  }

  private saveBlob(blob: Blob, fileName: string): void {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = fileName;
    link.click();
    URL.revokeObjectURL(url);
  }
}