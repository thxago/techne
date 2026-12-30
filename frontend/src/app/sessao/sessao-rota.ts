import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { tap } from 'rxjs';
import { API_BASE } from '../api/api';
import { Sessao } from './sessao';

export const comSessao: CanActivateFn = async () => {
  const sessao = inject(Sessao);
  const router = inject(Router);
  try {
    if (await sessao.verificar()) {
      return true;
    }
  } catch {
    // A tela de entrada também serve para tentar restabelecer a conexão.
  }
  return router.createUrlTree(['/entrar']);
};

export const sessaoExpirada: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(`${API_BASE}/`) || req.url.startsWith(`${API_BASE}/sessao`)) {
    return next(req);
  }
  const sessao = inject(Sessao);
  const router = inject(Router);
  return next(req).pipe(
    tap({
      error: (erro: unknown) => {
        if (erro instanceof HttpErrorResponse && erro.status === 401 && sessao.atual()) {
          sessao.encerrar();
          void router.navigateByUrl('/entrar', { replaceUrl: true });
        }
      },
    }),
  );
};
