import { Component, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { problemaApi, ProblemaApi, semErroNoCampo } from '../api/problema-api';
import { Aluno, CadastrosApi, Turma } from '../cadastros/cadastros.api';
import { Sessao } from '../sessao/sessao';
import { erroDoCampo } from '../shared/formulario';
import { MatriculasLista } from './matriculas-lista';
import {
  AcaoMatricula,
  FiltroMatriculas,
  Matricula,
  MatriculaEntrada,
  MatriculasApi,
  PaginaMatriculas,
  statusMatricula,
  StatusMatricula,
} from './matriculas.api';

interface ResultadoConsulta extends FiltroMatriculas, PaginaMatriculas {
  readonly pagina: number;
}

@Component({
  selector: 'app-matriculas',
  imports: [ReactiveFormsModule, RouterLink, MatriculasLista],
  templateUrl: './matriculas.html',
})
export class Matriculas {
  private readonly api = inject(MatriculasApi);
  private readonly cadastros = inject(CadastrosApi);
  protected readonly podeEscrever = inject(Sessao).podeEscrever;
  protected readonly estadosMatricula = statusMatricula;
  protected readonly estados = Object.entries(statusMatricula);
  protected readonly alunos = signal<Aluno[]>([]);
  protected readonly turmas = signal<Turma[]>([]);
  protected readonly nomesAlunos = computed(
    () => new Map(this.alunos().map(({ id, nome }) => [id, `${nome} (#${id})`])),
  );
  protected readonly codigosTurmas = computed(
    () => new Map(this.turmas().map(({ id, codigo }) => [id, `${codigo} (#${id})`])),
  );

  protected readonly criacao = new FormGroup({
    alunoId: new FormControl<number | null>(null, Validators.required),
    turmaId: new FormControl<number | null>(null, Validators.required),
  });
  protected readonly filtro = new FormGroup({
    por: new FormControl<FiltroMatriculas['por']>('alunos', { nonNullable: true }),
    id: new FormControl<number | null>(null, Validators.required),
    status: new FormControl<StatusMatricula | ''>('', { nonNullable: true }),
  });

  protected readonly opcoesCarregadas = signal(false);
  protected readonly carregandoOpcoes = signal(false);
  protected readonly buscando = signal(false);
  protected readonly processando = signal(false);
  protected readonly ocupado = computed(
    () => this.carregandoOpcoes() || this.buscando() || this.processando(),
  );
  protected readonly erroOpcoes = signal('');
  protected readonly erroConsulta = signal('');
  protected readonly erroCriacao = signal<ProblemaApi | null>(null);
  protected readonly sucessoCriacao = signal('');
  protected readonly erroAcao = signal('');
  protected readonly sucessoAcao = signal('');
  protected readonly erroAtualizacao = signal('');

  private readonly ultima = signal<Matricula | null>(null);
  protected readonly resultado = signal<ResultadoConsulta | null>(null);
  protected readonly ultimaForaDaConsulta = computed(() => {
    const ultima = this.ultima();
    return ultima && !this.naConsulta(ultima.id) ? ultima : null;
  });

  constructor() {
    void this.carregarOpcoes();
  }

  protected async carregarOpcoes() {
    if (this.ocupado()) {
      return;
    }
    this.carregandoOpcoes.set(true);
    this.erroOpcoes.set('');
    try {
      const [alunos, turmas] = await Promise.all([
        this.cadastros.alunos.listar(),
        this.cadastros.turmas.listar(),
      ]);
      this.alunos.set(alunos);
      this.turmas.set(turmas);
      this.opcoesCarregadas.set(true);
    } catch (erro) {
      this.erroOpcoes.set(problemaApi(erro).mensagem);
    } finally {
      this.carregandoOpcoes.set(false);
    }
  }

  protected erroCampoCriacao(campo: keyof MatriculaEntrada) {
    return erroDoCampo(this.criacao.controls[campo], campo, this.erroCriacao());
  }

  protected limparErroCriacao(campo: keyof MatriculaEntrada) {
    this.erroCriacao.update((erro) => semErroNoCampo(erro, campo));
  }

  protected erroCampoConsulta() {
    return erroDoCampo(this.filtro.controls.id, 'id');
  }

  protected mudarTipoConsulta() {
    this.filtro.controls.id.reset();
  }

  protected tituloConsulta({ por, id }: FiltroMatriculas) {
    return por === 'alunos'
      ? `Aluno: ${this.nomesAlunos().get(id) ?? '#' + id}`
      : `Turma: ${this.codigosTurmas().get(id) ?? '#' + id}`;
  }

  protected async consultar() {
    if (this.ocupado() || !this.opcoesCarregadas()) {
      return;
    }
    this.filtro.markAllAsTouched();
    const { por, id, status } = this.filtro.getRawValue();
    if (id !== null) {
      await this.buscar({ por, id, status }, 0);
    }
  }

  protected async mudarPagina(direcao: -1 | 1) {
    const atual = this.resultado();
    if (!atual || this.ocupado() || (direcao < 0 ? atual.pagina === 0 : !atual.temProxima)) {
      return;
    }
    await this.buscar(atual, atual.pagina + direcao);
  }

  protected async criar() {
    if (!this.podeEscrever() || this.ocupado() || !this.opcoesCarregadas()) {
      return;
    }
    this.criacao.markAllAsTouched();
    this.erroCriacao.set(null);
    this.sucessoCriacao.set('');
    this.limparFeedbackAcao();
    const { alunoId, turmaId } = this.criacao.getRawValue();
    if (alunoId === null || turmaId === null) {
      return;
    }
    const entrada = { alunoId, turmaId };
    this.processando.set(true);
    try {
      const criada = await this.api.criar(entrada);
      this.ultima.set(criada);
      this.aplicarResposta(criada);
      this.sucessoCriacao.set(`Matrícula #${criada.id} criada: ${statusMatricula[criada.status]}.`);
      this.criacao.reset();
      await this.recarregarConsulta(entrada);
    } catch (erro) {
      const falha = problemaApi(erro);
      this.erroCriacao.set(falha);
      if (falha.status === 409) {
        await this.recarregarAposConflito(entrada);
      }
    } finally {
      this.processando.set(false);
    }
  }

  protected async alterar(acao: AcaoMatricula) {
    if (!this.podeEscrever() || this.ocupado()) {
      return;
    }
    this.sucessoCriacao.set('');
    this.limparFeedbackAcao();
    this.processando.set(true);
    try {
      const atual = await this.api.alterar(acao);
      this.aplicarResposta(atual);
      this.sucessoAcao.set(`Matrícula #${atual.id}: ${statusMatricula[atual.status]}.`);
      await this.recarregarConsulta(atual);
    } catch (erro) {
      const falha = problemaApi(erro);
      this.erroAcao.set(falha.mensagem);
      if (falha.status === 409) {
        await this.recarregarAposConflito(acao.matricula);
      }
    } finally {
      this.processando.set(false);
    }
  }

  private async buscar(filtro: FiltroMatriculas, pagina: number) {
    this.buscando.set(true);
    this.erroConsulta.set('');
    try {
      let resultado = await this.api.consultar(filtro, pagina);
      if (pagina > 0 && !resultado.matriculas.length) {
        pagina = 0;
        resultado = await this.api.consultar(filtro, pagina);
      }
      this.resultado.set({ ...filtro, ...resultado, pagina });
      const ultima = resultado.matriculas.find(({ id }) => id === this.ultima()?.id);
      if (ultima) {
        this.ultima.set(ultima);
      }
    } catch (erro) {
      this.erroConsulta.set(problemaApi(erro).mensagem);
    } finally {
      this.buscando.set(false);
    }
  }

  private async recarregarConsulta(matricula: MatriculaEntrada) {
    const consulta = this.resultado();
    if (consulta && pertenceA(matricula, consulta)) {
      await this.buscar(consulta, consulta.pagina);
    }
  }

  private async recarregarAposConflito(matricula: MatriculaEntrada) {
    const ultima = this.ultima();
    const relerUltima =
      ultima &&
      ultima.alunoId === matricula.alunoId &&
      ultima.turmaId === matricula.turmaId &&
      !this.naConsulta(ultima.id);
    await Promise.all([
      this.recarregarConsulta(matricula),
      relerUltima ? this.recarregarUltima(ultima.id) : undefined,
    ]);
  }

  private async recarregarUltima(id: number) {
    try {
      this.aplicarResposta(await this.api.obter(id));
    } catch (erro) {
      this.erroAtualizacao.set(`Não foi possível reler a matrícula. ${problemaApi(erro).mensagem}`);
    }
  }

  private aplicarResposta(matricula: Matricula) {
    if (matricula.id === this.ultima()?.id) {
      this.ultima.set(matricula);
    }
    this.resultado.update((atual) => {
      if (!atual || !atual.matriculas.some(({ id }) => id === matricula.id)) {
        return atual;
      }
      const matriculas = atual.matriculas
        .map((item) => (item.id === matricula.id ? matricula : item))
        .filter(({ status }) => !atual.status || status === atual.status);
      return { ...atual, matriculas };
    });
  }

  private naConsulta(id: number) {
    return this.resultado()?.matriculas.some((matricula) => matricula.id === id) ?? false;
  }

  private limparFeedbackAcao() {
    this.erroAcao.set('');
    this.sucessoAcao.set('');
    this.erroAtualizacao.set('');
  }
}

function pertenceA(matricula: MatriculaEntrada, filtro: FiltroMatriculas) {
  return filtro.id === (filtro.por === 'alunos' ? matricula.alunoId : matricula.turmaId);
}
