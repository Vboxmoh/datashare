import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: 'login',
    title: 'Connexion - DataShare',
    loadComponent: () => import('./pages/login/login').then(m => m.Login)
  },
  {
    path: 'register',
    title: 'Créer un compte - DataShare',
    loadComponent: () => import('./pages/register/register').then(m => m.Register)
  }
];