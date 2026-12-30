import { HttpErrorResponse, HttpParams } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { Api } from '../api/api';

interface Usuario {
  readonly papel: 'GESTOR' | 'CONSULTA';
}

@Injectable({ providedIn: 'root' })
export class Sessao {
  private readonly api = inject(Api);
  private readonly usuario = signal<Usuario | null>(null);
  private carregamento?: Promise<Usuario | null>;
  readonly atual = this.usuario.asReadonly();
  readonly podeEscrever = computed(() => this.usuario()?.papel === 'GESTOR');

  verificar() {
    if (this.usuario()) {
      return Promise.resolve(this.usuario());
    }
    this.carregamento ??= this.api
      .requisitar<Usuario>('GET', '/sessao')
      .then((usuario) => {
        this.usuario.set(usuario);
        return usuario;
      })
      .catch((erro: unknown) => {
        if (erro instanceof HttpErrorResponse && erro.status === 401) {
          return null;
        }
        throw erro;
      })
      .finally(() => {
        this.carregamento = undefined;
      });
    return this.carregamento;
  }

  async entrar(usuario: string, senha: string) {
    await this.csrf();
    await this.api.requisitar<void>(
      'POST',
      '/sessao/login',
      new HttpParams({ fromObject: { usuario, senha } }),
    );
    await this.csrf();
    this.encerrar();
    await this.verificar();
  }

  async sair() {
    await this.csrf();
    try {
      await this.api.requisitar<void>('POST', '/sessao/logout');
    } catch (erro) {
      if (!(erro instanceof HttpErrorResponse) || erro.status !== 401) {
        throw erro;
      }
    }
    this.encerrar();
  }

  encerrar() {
    this.usuario.set(null);
  }

  private csrf() {
    return this.api.requisitar<void>('GET', '/sessao/csrf');
  }
}
