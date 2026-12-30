import { Component, input, output } from '@angular/core';
import { AcaoMatricula, Matricula, statusMatricula } from './matriculas.api';

@Component({
  selector: 'app-matriculas-lista',
  templateUrl: './matriculas-lista.html',
})
export class MatriculasLista {
  readonly matriculas = input.required<readonly Matricula[]>();
  readonly alunos = input.required<ReadonlyMap<number, string>>();
  readonly turmas = input.required<ReadonlyMap<number, string>>();
  readonly bloqueada = input.required<boolean>();
  readonly podeEscrever = input.required<boolean>();
  readonly tituloId = input.required<string>();
  readonly alterar = output<AcaoMatricula>();
  protected readonly statusMatricula = statusMatricula;
}
