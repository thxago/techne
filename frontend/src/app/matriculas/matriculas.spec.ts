import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Sessao } from '../sessao/sessao';
import { Matriculas } from './matriculas';
import { Matricula } from './matriculas.api';

describe('Fluxo de matrículas', () => {
  let fixture: ComponentFixture<Matriculas>;
  let http: HttpTestingController;
  let pagina: HTMLElement;
  const podeEscrever = signal(true);
  const pendente: Matricula = { id: 3, alunoId: 1, turmaId: 2, status: 'PENDENTE' };
  const confirmada: Matricula = { ...pendente, status: 'CONFIRMADA' };
  const cancelada: Matricula = { ...pendente, status: 'CANCELADA' };
  const urlPorAluno = '/api/v1/alunos/1/matriculas?pagina=0';
  const urlPorTurma = '/api/v1/turmas/2/matriculas?pagina=0';

  beforeEach(async () => {
    podeEscrever.set(true);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: Sessao, useValue: { podeEscrever } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Matriculas);
    pagina = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http
      .expectOne('/api/v1/alunos')
      .flush([{ id: 1, nome: 'Ana Lima', email: 'ana@example.test' }]);
    http
      .expectOne('/api/v1/turmas')
      .flush([{ id: 2, codigo: 'ALG-01', disciplinaId: 8, capacidade: 1, status: 'ABERTA' }]);
    await renderizar(() => expect(botao('Criar matrícula').matches(':disabled')).toBe(false));
  });

  afterEach(() => http.verify());

  it('cria, confirma e cancela exibindo apenas o estado recebido, consultável por turma e por aluno', async () => {
    const criacao = criar();
    expect(criacao.request.body).toEqual({ alunoId: 1, turmaId: 2 });
    expect(estado()).toBeUndefined();
    criacao.flush(pendente, { status: 201, statusText: 'Created' });
    await renderizar(() => expect(estado()).toBe('PENDENTE'));

    selecionar('consulta-por', 1);
    fixture.detectChanges();
    selecionar('consulta-entidade');
    botao('Consultar').click();
    http.expectOne(urlPorTurma).flush([pendente]);
    await renderizar(() =>
      expect(pagina.querySelector('#titulo-resultado-consulta')?.textContent).toContain('ALG-01'),
    );
    expect(pagina.querySelectorAll('tbody tr')).toHaveLength(1);

    botao('Confirmar matrícula #3').click();
    fixture.detectChanges();
    expect(estado()).toBe('PENDENTE');
    http.expectOne({ method: 'POST', url: '/api/v1/matriculas/3/confirmacao' }).flush(confirmada);
    await renderizar(() => expect(estado()).toBe('CONFIRMADA'));
    http.expectOne(urlPorTurma).flush([confirmada]);
    await renderizar(() => expect(botao('Cancelar matrícula #3').matches(':disabled')).toBe(false));

    botao('Cancelar matrícula #3').click();
    http.expectOne({ method: 'POST', url: '/api/v1/matriculas/3/cancelamento' }).flush(cancelada);
    await renderizar(() => expect(estado()).toBe('CANCELADA'));
    http.expectOne(urlPorTurma).flush([cancelada]);
    await renderizar(() => expect(botao('Consultar').matches(':disabled')).toBe(false));
    expect(pagina.querySelector('[aria-label="Cancelar matrícula #3"]')).toBeNull();

    selecionar('consulta-por', 0);
    fixture.detectChanges();
    selecionar('consulta-entidade');
    botao('Consultar').click();
    http.expectOne(urlPorAluno).flush([cancelada]);
    await renderizar(() =>
      expect(pagina.querySelector('#titulo-resultado-consulta')?.textContent).toContain('Ana Lima'),
    );
    expect(estado()).toBe('CANCELADA');
  });

  it.each([
    { code: 'SEM_VAGAS', mensagem: 'Não há vagas', atual: pendente },
    { code: 'TRANSICAO_INVALIDA', mensagem: 'estado atual', atual: cancelada },
  ])(
    'mostra $code como erro e só atualiza pelo resultado da releitura',
    async ({ code, mensagem, atual }) => {
      selecionar('consulta-entidade');
      botao('Consultar').click();
      http.expectOne(urlPorAluno).flush([pendente]);
      await renderizar(() => expect(estado()).toBe('PENDENTE'));

      botao('Confirmar matrícula #3').click();
      conflito('/api/v1/matriculas/3/confirmacao', code);
      await renderizar(() =>
        expect(pagina.querySelector('[role="alert"]')?.textContent).toContain(mensagem),
      );
      expect(pagina.querySelector('.sucesso')).toBeNull();
      expect(estado()).toBe('PENDENTE');

      http.expectOne(urlPorAluno).flush([atual]);
      await renderizar(() => expect(botao('Consultar').matches(':disabled')).toBe(false));
      expect(estado()).toBe(atual.status);
      expect(pagina.querySelector('[role="alert"]')?.textContent).toContain(mensagem);
      expect(pagina.querySelector('.sucesso')).toBeNull();
    },
  );

  it('relê a última matrícula após conflito mesmo sem uma consulta aberta', async () => {
    criar().flush(pendente, { status: 201, statusText: 'Created' });
    await renderizar(() => expect(estado()).toBe('PENDENTE'));
    botao('Confirmar matrícula #3').click();
    conflito('/api/v1/matriculas/3/confirmacao', 'TRANSICAO_INVALIDA');
    await renderizar(() =>
      expect(pagina.querySelector('[role="alert"]')?.textContent).toContain('estado atual'),
    );
    http.expectOne({ method: 'GET', url: '/api/v1/matriculas/3' }).flush(cancelada);
    await renderizar(() => expect(estado()).toBe('CANCELADA'));
    expect(pagina.querySelector('.sucesso')).toBeNull();
  });

  it('preserva os filtros da criação duplicada e atualiza o vínculo já exibido', async () => {
    criar().flush(pendente, { status: 201, statusText: 'Created' });
    await renderizar(() => expect(estado()).toBe('PENDENTE'));
    criar().flush(
      { code: 'MATRICULA_DUPLICADA' },
      {
        status: 409,
        statusText: 'Conflict',
        headers: { 'Content-Type': 'application/problem+json' },
      },
    );
    await renderizar(() =>
      expect(pagina.querySelector('[role="alert"]')?.textContent).toContain(
        'Já existe uma matrícula',
      ),
    );
    http.expectOne('/api/v1/matriculas/3').flush(confirmada);
    await renderizar(() => expect(estado()).toBe('CONFIRMADA'));
    expect(pagina.querySelector<HTMLSelectElement>('#nova-matricula-aluno')?.selectedIndex).toBe(1);
    expect(pagina.querySelector<HTMLSelectElement>('#nova-matricula-turma')?.selectedIndex).toBe(1);
    expect(pagina.querySelector('.sucesso')).toBeNull();
  });

  it('navega pelas páginas filtradas em modo consulta sem oferecer ações de escrita', async () => {
    podeEscrever.set(false);
    fixture.detectChanges();
    selecionar('consulta-por', 1);
    fixture.detectChanges();
    selecionar('consulta-entidade');
    selecionar('consulta-status', 1);
    botao('Consultar').click();
    const filtro = { headers: { 'X-Tem-Proxima-Pagina': 'true' } };
    http.expectOne(`${urlPorTurma}&status=PENDENTE`).flush([pendente], filtro);
    await renderizar(() => expect(botao('Próxima').disabled).toBe(false));
    expect(pagina.querySelector('#titulo-criacao')).toBeNull();
    expect(pagina.querySelector('[aria-label="Confirmar matrícula #3"]')).toBeNull();
    expect(botao('Anterior').disabled).toBe(true);

    botao('Próxima').click();
    http
      .expectOne('/api/v1/turmas/2/matriculas?pagina=1&status=PENDENTE')
      .flush([{ ...pendente, id: 4 }], { headers: { 'X-Tem-Proxima-Pagina': 'false' } });
    await renderizar(() => expect(pagina.querySelector('tbody th')?.textContent).toBe('#4'));
    expect(pagina.textContent).toContain('Página 2');
    expect(botao('Próxima').disabled).toBe(true);

    botao('Anterior').click();
    http.expectOne(`${urlPorTurma}&status=PENDENTE`).flush([pendente], filtro);
    await renderizar(() => expect(pagina.querySelector('tbody th')?.textContent).toBe('#3'));
    expect(pagina.textContent).toContain('Página 1');
  });

  it('reconsulta os pendentes e volta à primeira página quando a transição esvazia a última', async () => {
    selecionar('consulta-entidade');
    selecionar('consulta-status', 1);
    botao('Consultar').click();
    http
      .expectOne(`${urlPorAluno}&status=PENDENTE`)
      .flush([{ ...pendente, id: 2 }], { headers: { 'X-Tem-Proxima-Pagina': 'true' } });
    await renderizar(() => expect(botao('Próxima').disabled).toBe(false));
    botao('Próxima').click();
    const paginaDois = '/api/v1/alunos/1/matriculas?pagina=1&status=PENDENTE';
    http.expectOne(paginaDois).flush([pendente]);
    await renderizar(() => expect(pagina.querySelector('tbody th')?.textContent).toBe('#3'));
    botao('Confirmar matrícula #3').click();
    http.expectOne({ method: 'POST', url: '/api/v1/matriculas/3/confirmacao' }).flush(confirmada);
    (await vi.waitFor(() => http.expectOne(paginaDois))).flush([]);
    (await vi.waitFor(() => http.expectOne(`${urlPorAluno}&status=PENDENTE`))).flush([
      { ...pendente, id: 2 },
    ]);
    await renderizar(() => expect(pagina.querySelector('tbody th')?.textContent).toBe('#2'));
    expect(pagina.textContent).toContain('Página 1');
  });

  function criar() {
    selecionar('nova-matricula-aluno');
    selecionar('nova-matricula-turma');
    botao('Criar matrícula').click();
    return http.expectOne({ method: 'POST', url: '/api/v1/matriculas' });
  }

  function conflito(url: string, code: string) {
    http.expectOne({ method: 'POST', url }).flush(
      { code },
      {
        status: 409,
        statusText: 'Conflict',
        headers: { 'Content-Type': 'application/problem+json' },
      },
    );
  }

  function estado() {
    return pagina.querySelector('[data-estado]')?.getAttribute('data-estado');
  }

  function selecionar(id: string, indice = 1) {
    const elemento = pagina.querySelector<HTMLSelectElement>(`#${id}`);
    if (!elemento || !elemento.options[indice]) {
      throw new Error(`Opção não encontrada: ${id}[${indice}]`);
    }
    elemento.selectedIndex = indice;
    elemento.dispatchEvent(new Event('change', { bubbles: true }));
  }

  function botao(rotulo: string) {
    const elemento = Array.from(pagina.querySelectorAll('button')).find(
      (item) => (item.getAttribute('aria-label') ?? item.textContent.trim()) === rotulo,
    );
    if (!elemento) {
      throw new Error(`Botão não encontrado: ${rotulo}`);
    }
    return elemento;
  }

  function renderizar(verificar: () => void) {
    return vi.waitFor(() => {
      fixture.detectChanges();
      verificar();
    });
  }
});
