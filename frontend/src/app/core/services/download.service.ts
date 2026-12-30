import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { DownloadInfo } from '../models/download.model';

@Injectable({ providedIn: 'root' })
export class DownloadService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = `${environment.apiUrl}/download`;

  getInfo(token: string): Observable<DownloadInfo> {
    return this.http.get<DownloadInfo>(`${this.apiUrl}/${encodeURIComponent(token)}`);
  }

  download(token: string, password?: string): Observable<Blob> {
    const body = password ? { password } : null;
    return this.http.post(`${this.apiUrl}/${encodeURIComponent(token)}`, body, { responseType: 'blob' });
  }
}