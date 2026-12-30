import { Routes } from '@angular/router';
import { cadastros, TIPO_CADASTRO, tiposCadastro } from './cadastros/definicoes';
import { Inicio } from './inicio';
import { comSessao } from './sessao/sessao-rota';

export const linksNavegacao = [
  { caminho: '/', rotulo: 'Início' },
  ...tiposCadastro.map((tipo) => ({ caminho: `/${tipo}`, rotulo: cadastros[tipo].titulo })),
  { caminho: '/matriculas', rotulo: 'Matrículas' },
];

export const routes: Routes = [
  {
    path: 'entrar',
    title: 'Entrar na secretaria',
    loadComponent: () => import('./sessao/entrar').then((modulo) => modulo.Entrar),
  },
  {
    path: '',
    canActivateChild: [comSessao],
    children: [
      { path: '', component: Inicio, title: 'Sistema acadêmico de matrículas' },
      ...tiposCadastro.map((tipo) => ({
        path: tipo,
        title: cadastros[tipo].titulo,
        providers: [{ provide: TIPO_CADASTRO, useValue: tipo }],
        loadComponent: () => import('./cadastros/cadastros').then((modulo) => modulo.Cadastros),
      })),
      {
        path: 'matriculas',
        title: 'Matrículas',
        loadComponent: () => import('./matriculas/matriculas').then((modulo) => modulo.Matriculas),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
