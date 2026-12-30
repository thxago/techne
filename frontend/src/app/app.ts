import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { problemaApi } from './api/problema-api';
import { linksNavegacao } from './app.routes';
import { Sessao } from './sessao/sessao';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './app.html',
})
export class App {
  private readonly router = inject(Router);
  protected readonly sessao = inject(Sessao);
  protected readonly links = linksNavegacao;
  protected readonly saindo = signal(false);
  protected readonly erroSaida = signal('');

  protected async sair() {
    if (this.saindo()) {
      return;
    }
    this.saindo.set(true);
    this.erroSaida.set('');
    try {
      await this.sessao.sair();
      await this.router.navigateByUrl('/entrar', { replaceUrl: true });
    } catch (erro) {
      this.erroSaida.set(problemaApi(erro).mensagem);
    } finally {
      this.saindo.set(false);
    }
  }
}
