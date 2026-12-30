import { Component, computed, ElementRef, inject, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { problemaApi, ProblemaApi, semErroNoCampo } from '../api/problema-api';
import { Sessao } from '../sessao/sessao';
import { erroDoCampo, textoObrigatorio } from '../shared/formulario';
import {
  CadastrosApi,
  Curso,
  RecursoCadastro,
  RegistroCadastro,
  statusTurma,
  StatusTurma,
} from './cadastros.api';
import { cadastros, CampoCadastro, rotuloCampo, TIPO_CADASTRO } from './definicoes';

const limitesTexto = { nome: 160, email: 254, codigo: 40 };
const capacidadeMaxima = 2_147_483_647;

@Component({
  selector: 'app-cadastros',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './cadastros.html',
})
export class Cadastros {
  private readonly api = inject(CadastrosApi);
  protected readonly podeEscrever = inject(Sessao).podeEscrever;
  protected readonly tipo = inject(TIPO_CADASTRO);
  protected readonly definicao = cadastros[this.tipo];
  protected readonly rotuloCampo = rotuloCampo;
  protected readonly cadastros = cadastros;
  protected readonly limitesTexto = limitesTexto;
  protected readonly capacidadeMaxima = capacidadeMaxima;
  protected readonly estadosTurma = Object.entries(statusTurma);

  protected readonly formulario = new FormGroup({
    nome: new FormControl('', {
      nonNullable: true,
      validators: textoObrigatorio(limitesTexto.nome),
    }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [...textoObrigatorio(limitesTexto.email), Validators.email],
    }),
    cursoId: new FormControl<number | null>(null, Validators.required),
    codigo: new FormControl('', {
      nonNullable: true,
      validators: textoObrigatorio(limitesTexto.codigo),
    }),
    disciplinaId: new FormControl<number | null>(null, Validators.required),
    capacidade: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(1),
      Validators.max(capacidadeMaxima),
      ({ value }) => (value === null || Number.isInteger(value) ? null : { inteiro: true }),
    ]),
    status: new FormControl<StatusTurma>('ABERTA', { nonNullable: true }),
  });

  private readonly camposFormulario =
    viewChild<ElementRef<HTMLFieldSetElement>>('camposFormulario');
  protected readonly registros = signal<RegistroCadastro[]>([]);
  protected readonly opcoes = signal<Curso[]>([]);
  protected readonly edicao = signal<number | null>(null);
  protected readonly carregado = signal(false);
  protected readonly carregando = signal(false);
  protected readonly gravando = signal(false);
  protected readonly ocupado = computed(() => this.carregando() || this.gravando());
  protected readonly erroCarga = signal('');
  protected readonly erro = signal<ProblemaApi | null>(null);
  protected readonly sucesso = signal('');

  constructor() {
    for (const campo of Object.keys(rotuloCampo) as CampoCadastro[]) {
      if (!this.definicao.campos.includes(campo)) {
        this.formulario.controls[campo].disable();
      }
    }
    void this.carregar();
  }

  protected erroCampo(campo: CampoCadastro) {
    return erroDoCampo(this.formulario.controls[campo], campo, this.erro());
  }

  protected limparErroCampo(campo: CampoCadastro) {
    this.erro.update((erro) => semErroNoCampo(erro, campo));
  }

  protected celula(registro: RegistroCadastro, campo: CampoCadastro): string | number {
    if (campo === 'cursoId' || campo === 'disciplinaId') {
      const id = registro[campo];
      return this.opcoes().find((opcao) => opcao.id === id)?.nome ?? `#${id}`;
    }
    if (campo === 'status' && registro.status) {
      return statusTurma[registro.status];
    }
    return registro[campo] ?? '';
  }

  protected async carregar() {
    if (this.ocupado()) {
      return;
    }
    this.carregando.set(true);
    this.erroCarga.set('');
    try {
      const relacao = this.definicao.relacao;
      const [registros, opcoes] = await Promise.all([
        this.api[this.tipo].listar(),
        relacao ? this.api[relacao].listar() : [],
      ]);
      this.registros.set(registros);
      this.opcoes.set(opcoes);
      this.carregado.set(true);
    } catch (erro) {
      this.erroCarga.set(problemaApi(erro).mensagem);
    } finally {
      this.carregando.set(false);
    }
  }

  protected editar(registro: RegistroCadastro) {
    this.formulario.reset(registro);
    this.edicao.set(registro.id);
    this.erro.set(null);
    this.sucesso.set('');
    this.camposFormulario()?.nativeElement.querySelector<HTMLElement>('input, select')?.focus();
  }

  protected cancelarEdicao() {
    this.limparFormulario();
    this.sucesso.set('');
  }

  protected async salvar() {
    if (!this.podeEscrever() || this.ocupado() || !this.carregado()) {
      return;
    }
    this.erro.set(null);
    this.sucesso.set('');
    this.formulario.markAllAsTouched();
    if (this.formulario.invalid) {
      this.erro.set({ status: 0, mensagem: 'Revise os campos indicados.', campos: [] });
      return;
    }
    this.gravando.set(true);
    const id = this.edicao();
    try {
      const salvo = await this.enviar(id);
      this.registros.update((registros) =>
        id === null
          ? [...registros, salvo]
          : registros.map((registro) => (registro.id === id ? salvo : registro)),
      );
      this.limparFormulario();
      this.sucesso.set(
        id === null ? 'Cadastro criado com sucesso.' : 'Cadastro atualizado com sucesso.',
      );
    } catch (erro) {
      this.erro.set(problemaApi(erro));
    } finally {
      this.gravando.set(false);
    }
  }

  protected async excluir(registro: RegistroCadastro) {
    if (
      !this.podeEscrever() ||
      this.ocupado() ||
      !window.confirm(
        `Excluir ${this.definicao.singular} "${this.celula(registro, this.definicao.campos[0])}"?`,
      )
    ) {
      return;
    }
    this.gravando.set(true);
    this.erro.set(null);
    this.sucesso.set('');
    try {
      await this.api[this.tipo].excluir(registro.id);
      this.registros.update((registros) => registros.filter((item) => item.id !== registro.id));
      if (this.edicao() === registro.id) {
        this.limparFormulario();
      }
      this.sucesso.set('Cadastro excluído com sucesso.');
    } catch (erro) {
      this.erro.set(problemaApi(erro));
    } finally {
      this.gravando.set(false);
    }
  }

  private limparFormulario() {
    this.formulario.reset();
    this.edicao.set(null);
    this.erro.set(null);
  }

  private enviar(id: number | null): Promise<RegistroCadastro> {
    const { nome, email, cursoId, codigo, disciplinaId, capacidade, status } =
      this.formulario.getRawValue();
    switch (this.tipo) {
      case 'alunos':
        return gravar(this.api.alunos, id, { nome: nome.trim(), email });
      case 'cursos':
        return gravar(this.api.cursos, id, { nome: nome.trim() });
      case 'disciplinas':
        return gravar(this.api.disciplinas, id, {
          nome: nome.trim(),
          cursoId: obrigatorio(cursoId),
        });
      case 'turmas':
        return gravar(this.api.turmas, id, {
          codigo: codigo.trim(),
          disciplinaId: obrigatorio(disciplinaId),
          capacidade: obrigatorio(capacidade),
          status,
        });
    }
  }
}

function obrigatorio(valor: number | null): number {
  if (valor === null) {
    throw new Error('Campo numérico obrigatório não preenchido.');
  }
  return valor;
}

function gravar<Entrada, Saida extends RegistroCadastro>(
  recurso: RecursoCadastro<Entrada, Saida>,
  id: number | null,
  dados: Entrada,
) {
  return id === null ? recurso.criar(dados) : recurso.editar(id, dados);
}
