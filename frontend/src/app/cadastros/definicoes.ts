import { InjectionToken } from '@angular/core';
import { RegistroCadastro } from './cadastros.api';

export const tiposCadastro = ['alunos', 'cursos', 'disciplinas', 'turmas'] as const;
export type TipoCadastro = (typeof tiposCadastro)[number];
export const TIPO_CADASTRO = new InjectionToken<TipoCadastro>('tipo de cadastro');

export type CampoCadastro = Exclude<keyof RegistroCadastro, 'id'>;

interface DefinicaoCadastro {
  readonly titulo: string;
  readonly singular: string;
  readonly campos: readonly CampoCadastro[];
  readonly relacao?: 'cursos' | 'disciplinas';
}

export const cadastros: Record<TipoCadastro, DefinicaoCadastro> = {
  alunos: { titulo: 'Alunos', singular: 'aluno', campos: ['nome', 'email'] },
  cursos: { titulo: 'Cursos', singular: 'curso', campos: ['nome'] },
  disciplinas: {
    titulo: 'Disciplinas',
    singular: 'disciplina',
    campos: ['nome', 'cursoId'],
    relacao: 'cursos',
  },
  turmas: {
    titulo: 'Turmas',
    singular: 'turma',
    campos: ['codigo', 'disciplinaId', 'capacidade', 'status'],
    relacao: 'disciplinas',
  },
};

export const rotuloCampo: Record<CampoCadastro, string> = {
  nome: 'Nome',
  email: 'E-mail',
  cursoId: 'Curso',
  codigo: 'Código',
  disciplinaId: 'Disciplina',
  capacidade: 'Capacidade',
  status: 'Estado',
};
