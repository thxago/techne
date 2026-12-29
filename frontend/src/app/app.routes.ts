import { Routes } from '@angular/router';
import { Inicio } from './inicio';

export const routes: Routes = [
  { path: '', component: Inicio, title: 'Sistema acadêmico de matrículas' },
  { path: '**', redirectTo: '' },
];
