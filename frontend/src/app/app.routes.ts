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