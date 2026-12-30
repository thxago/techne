import { inject, Injectable } from '@angular/core';
import { Api } from '../api/api';

interface Registro {
  readonly id: number;
}

export interface CursoEntrada {
  readonly nome: string;
}

export interface AlunoEntrada {
  readonly nome: string;
  readonly email: string;
}

export interface DisciplinaEntrada {
  readonly nome: string;
  readonly cursoId: number;
}

export type StatusTurma = 'ABERTA' | 'FECHADA';

export interface TurmaEntrada {
  readonly codigo: string;
  readonly disciplinaId: number;
  readonly capacidade: number;
  readonly status: StatusTurma;
}

export type Aluno = AlunoEntrada & Registro;
export type Curso = CursoEntrada & Registro;
export type Disciplina = DisciplinaEntrada & Registro;
export type Turma = TurmaEntrada & Registro;
export type RegistroCadastro = Registro & Partial<AlunoEntrada & DisciplinaEntrada & TurmaEntrada>;

export const statusTurma: Record<StatusTurma, string> = { ABERTA: 'Aberta', FECHADA: 'Fechada' };

export interface RecursoCadastro<Entrada, Saida extends RegistroCadastro> {
  listar(): Promise<Saida[]>;
  criar(dados: Entrada): Promise<Saida>;
  editar(id: number, dados: Entrada): Promise<Saida>;
  excluir(id: number): Promise<void>;
}

@Injectable({ providedIn: 'root' })
export class CadastrosApi {
  private readonly api = inject(Api);

  readonly alunos = this.recurso<AlunoEntrada, Aluno>('alunos');
  readonly cursos = this.recurso<CursoEntrada, Curso>('cursos');
  readonly disciplinas = this.recurso<DisciplinaEntrada, Disciplina>('disciplinas');
  readonly turmas = this.recurso<TurmaEntrada, Turma>('turmas');

  private recurso<Entrada, Saida extends RegistroCadastro>(
    colecao: string,
  ): RecursoCadastro<Entrada, Saida> {
    const caminho = `/${colecao}`;
    return {
      listar: () => this.api.requisitar<Saida[]>('GET', caminho),
      criar: (dados) => this.api.requisitar<Saida>('POST', caminho, dados),
      editar: (id, dados) => this.api.requisitar<Saida>('PUT', `${caminho}/${id}`, dados),
      excluir: (id) => this.api.requisitar<void>('DELETE', `${caminho}/${id}`),
    };
  }
}
