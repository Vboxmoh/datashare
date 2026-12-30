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

  upload(file: File, expirationDays: number, password?: string): Observable<HttpEvent<FileResponse>> {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('expirationDays', String(expirationDays));
    if (password) {
      formData.append('password', password);
    }
    return this.http.post<FileResponse>(this.apiUrl, formData, {
      reportProgress: true,
      observe: 'events'
    });
  }

  deleteFile(id: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }
}