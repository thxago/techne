import { HttpErrorResponse } from '@angular/common/http';

interface ErroCampo {
  readonly field: string;
  readonly message: string;
}

export interface ProblemaApi {
  readonly status: number;
  readonly mensagem: string;
  readonly campos: readonly ErroCampo[];
}

export function problemaApi(erro: unknown): ProblemaApi {
  if (!(erro instanceof HttpErrorResponse)) {
    return { status: 0, mensagem: 'Não foi possível concluir a operação.', campos: [] };
  }

  const base = { status: erro.status, campos: [] };
  if (erro.status === 0 || [502, 503, 504].includes(erro.status)) {
    return {
      ...base,
      mensagem: 'Não foi possível conectar à API. Verifique a conexão e tente novamente.',
    };
  }

  const corpo: unknown = erro.error;
  if (erro.headers.get('content-type')?.includes('application/problem+json') && objeto(corpo)) {
    const erros: unknown = corpo['fieldErrors'];
    return {
      status: erro.status,
      mensagem:
        explicarConflito(corpo['code']) ??
        texto(corpo['detail']) ??
        texto(corpo['title']) ??
        `A API não conseguiu concluir a operação (HTTP ${erro.status}).`,
      campos: Array.isArray(erros) ? erros.filter(erroCampoValido) : [],
    };
  }

  return { ...base, mensagem: `A API não conseguiu concluir a operação (HTTP ${erro.status}).` };
}

export function semErroNoCampo(problema: ProblemaApi | null, campo: string): ProblemaApi | null {
  if (!problema) {
    return null;
  }
  return { ...problema, campos: problema.campos.filter((erro) => erro.field !== campo) };
}

function explicarConflito(codigo: unknown): string | undefined {
  switch (codigo) {
    case 'AUTENTICACAO_NECESSARIA':
      return 'Entre para acessar a secretaria.';
    case 'CREDENCIAIS_INVALIDAS':
      return 'Usuário ou senha inválidos.';
    case 'ACESSO_NEGADO':
      return 'A operação não é permitida para esta sessão. Verifique seu acesso.';
    case 'TURMA_FECHADA':
      return 'A turma está fechada. Reabra a turma antes de matricular ou confirmar.';
    case 'MATRICULA_DUPLICADA':
      return 'Já existe uma matrícula para este aluno nesta turma, mesmo que tenha sido cancelada.';
    case 'SEM_VAGAS':
      return 'Não há vagas disponíveis nesta turma. A matrícula não foi confirmada.';
    case 'TRANSICAO_INVALIDA':
      return 'Esta ação não é permitida no estado atual da matrícula.';
    case 'CAPACIDADE_INSUFICIENTE':
      return 'A capacidade não pode ser menor que a quantidade de matrículas confirmadas.';
    default:
      return undefined;
  }
}

function objeto(valor: unknown): valor is Record<string, unknown> {
  return typeof valor === 'object' && valor !== null;
}

function texto(valor: unknown): string | undefined {
  return typeof valor === 'string' && valor.trim() ? valor : undefined;
}

function erroCampoValido(valor: unknown): valor is ErroCampo {
  return (
    objeto(valor) && typeof valor['field'] === 'string' && typeof valor['message'] === 'string'
  );
}
