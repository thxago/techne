import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { problemaApi } from '../api/problema-api';
import { Sessao } from './sessao';

@Component({
  selector: 'app-entrar',
  imports: [ReactiveFormsModule],
  templateUrl: './entrar.html',
})
export class Entrar {
  private readonly sessao = inject(Sessao);
  private readonly router = inject(Router);
  protected readonly entrando = signal(false);
  protected readonly erro = signal('');
  protected readonly formulario = new FormGroup({
    usuario: new FormControl('', { nonNullable: true, validators: Validators.required }),
    senha: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected async entrar() {
    if (this.entrando() || this.formulario.invalid) {
      return;
    }
    this.entrando.set(true);
    this.erro.set('');
    const { usuario, senha } = this.formulario.getRawValue();
    this.formulario.controls.senha.reset();
    try {
      await this.sessao.entrar(usuario.trim(), senha);
      await this.router.navigateByUrl('/', { replaceUrl: true });
    } catch (erro) {
      this.erro.set(problemaApi(erro).mensagem);
    } finally {
      this.entrando.set(false);
    }
  }
}
