import { inject, Injectable } from '@angular/core';
import { Api } from '../api/api';

export interface MatriculaEntrada {
  readonly alunoId: number;
  readonly turmaId: number;
}

type StatusMatricula = 'PENDENTE' | 'CONFIRMADA' | 'CANCELADA';

export interface Matricula extends MatriculaEntrada {
  readonly id: number;
  readonly status: StatusMatricula;
}

export const statusMatricula: Record<StatusMatricula, string> = {
  PENDENTE: 'Pendente',
  CONFIRMADA: 'Confirmada',
  CANCELADA: 'Cancelada',
};

export interface FiltroMatriculas {
  readonly por: 'alunos' | 'turmas';
  readonly id: number;
}

export interface AcaoMatricula {
  readonly matricula: Matricula;
  readonly tipo: 'confirmacao' | 'cancelamento';
}

@Injectable({ providedIn: 'root' })
export class MatriculasApi {
  private readonly api = inject(Api);

  criar(dados: MatriculaEntrada) {
    return this.api.requisitar<Matricula>('POST', '/matriculas', dados);
  }

  consultar({ por, id }: FiltroMatriculas) {
    return this.api.requisitar<Matricula[]>('GET', `/${por}/${id}/matriculas`);
  }

  obter(id: number) {
    return this.api.requisitar<Matricula>('GET', `/matriculas/${id}`);
  }

  alterar({ matricula, tipo }: AcaoMatricula) {
    return this.api.requisitar<Matricula>('POST', `/matriculas/${matricula.id}/${tipo}`);
  }
}
