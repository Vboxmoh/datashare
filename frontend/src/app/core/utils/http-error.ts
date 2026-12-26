import { HttpErrorResponse } from '@angular/common/http';
import { ApiError } from '../models/auth.model';

export function getErrorMessage(error: HttpErrorResponse): string {
  if (error.status === 0) {
    return 'Impossible de joindre le serveur. Vérifiez votre connexion et réessayez.';
  }
  const body = error.error as ApiError | null;
  return body?.message ?? 'Une erreur inattendue est survenue. Réessayez plus tard.';
}