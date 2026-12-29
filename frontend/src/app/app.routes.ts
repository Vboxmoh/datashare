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