import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Sessao } from '../sessao/sessao';
import { Cadastros } from './cadastros';
import { TIPO_CADASTRO } from './definicoes';

describe('Cadastro de alunos', () => {
  let fixture: ComponentFixture<Cadastros>;
  let http: HttpTestingController;
  let pagina: HTMLElement;
  const alunosUrl = '/api/v1/alunos';
  const aluna = { id: 1, nome: 'Ana Lima', email: 'ana@example.test' };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: Sessao, useValue: { podeEscrever: signal(true) } },
        { provide: TIPO_CADASTRO, useValue: 'alunos' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Cadastros);
    pagina = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('valida campos, envia dados válidos e só exibe o cadastro após a resposta', async () => {
    expect(pagina.textContent).toContain('Carregando cadastros');
    http.expectOne(alunosUrl).flush([]);
    await renderizar(() => expect(pagina.textContent).toContain('Nenhum cadastro nesta lista'));

    preencher('nome', '  ');
    preencher('email', 'invalido');
    botao('Cadastrar').click();
    fixture.detectChanges();
    expect(pagina.querySelector('#cadastro-nome')?.getAttribute('aria-invalid')).toBe('true');
    expect(pagina.querySelector('#cadastro-email-erro')?.textContent).toContain('e-mail válido');
    http.expectNone({ method: 'POST', url: alunosUrl });

    preencher('nome', aluna.nome);
    preencher('email', aluna.email);
    botao('Cadastrar').click();
    const requisicao = http.expectOne({ method: 'POST', url: alunosUrl });
    expect(requisicao.request.body).toEqual({ nome: aluna.nome, email: aluna.email });
    expect(pagina.querySelector('tbody')).toBeNull();
    requisicao.flush(aluna, { status: 201, statusText: 'Created' });
    await renderizar(() =>
      expect(pagina.querySelector('.sucesso')?.textContent).toContain('Cadastro criado'),
    );
    expect(pagina.querySelector('tbody')?.textContent).toContain(aluna.nome);
  });

  it('associa a validação da API ao campo e conserva o rascunho da edição', async () => {
    http.expectOne(alunosUrl).flush([aluna]);
    await renderizar(() =>
      expect(pagina.querySelector('tbody')?.textContent).toContain(aluna.nome),
    );
    botao('Editar aluno Ana Lima #1').click();
    fixture.detectChanges();
    preencher('email', 'outro@example.test');
    botao('Salvar edição').click();
    http.expectOne({ method: 'PUT', url: `${alunosUrl}/1` }).flush(
      {
        detail: 'Revise os dados.',
        fieldErrors: [{ field: 'email', message: 'Confira o e-mail.' }],
      },
      {
        status: 400,
        statusText: 'Bad Request',
        headers: { 'Content-Type': 'application/problem+json' },
      },
    );
    await renderizar(() =>
      expect(pagina.querySelector('#cadastro-email-erro')?.textContent).toBe('Confira o e-mail.'),
    );
    const email = pagina.querySelector<HTMLInputElement>('#cadastro-email');
    expect(email?.value).toBe('outro@example.test');
    expect(
      pagina.querySelector(`[id="${email?.getAttribute('aria-describedby')}"]`)?.textContent,
    ).toContain('Confira o e-mail.');
    expect(pagina.querySelector('tbody')?.textContent).toContain(aluna.email);
  });

  it('pede confirmação da exclusão e conserva o registro se houver vínculos', async () => {
    http.expectOne(alunosUrl).flush([aluna]);
    await renderizar(() =>
      expect(pagina.querySelector('tbody')?.textContent).toContain(aluna.nome),
    );
    const confirmar = vi
      .spyOn(window, 'confirm')
      .mockReturnValueOnce(false)
      .mockReturnValueOnce(true);
    try {
      const excluir = botao('Excluir aluno Ana Lima #1');
      excluir.click();
      http.expectNone({ method: 'DELETE', url: `${alunosUrl}/1` });

      excluir.click();
      http.expectOne({ method: 'DELETE', url: `${alunosUrl}/1` }).flush(
        {
          code: 'CONFLITO_INTEGRIDADE',
          detail: 'Remova os registros vinculados antes de excluir.',
        },
        {
          status: 409,
          statusText: 'Conflict',
          headers: { 'Content-Type': 'application/problem+json' },
        },
      );
      await renderizar(() =>
        expect(pagina.querySelector('[role="alert"]')?.textContent).toContain(
          'registros vinculados',
        ),
      );
      expect(pagina.querySelector('tbody')?.textContent).toContain(aluna.nome);
      expect(pagina.querySelector('.sucesso')).toBeNull();
    } finally {
      confirmar.mockRestore();
    }
  });

  it('explica a falha de conexão e permite carregar novamente', async () => {
    http.expectOne(alunosUrl).error(new ProgressEvent('error'));
    await renderizar(() =>
      expect(pagina.querySelector('[role="alert"]')?.textContent).toContain('conectar à API'),
    );
    expect(pagina.textContent).not.toContain('Nenhum cadastro nesta lista');

    botao('Tentar novamente').click();
    http.expectOne(alunosUrl).flush([]);
    await renderizar(() => expect(pagina.textContent).toContain('Nenhum cadastro nesta lista'));
    expect(pagina.querySelector('[role="alert"]')).toBeNull();
  });

  function preencher(campo: string, valor: string) {
    const input = pagina.querySelector<HTMLInputElement>(`#cadastro-${campo}`);
    if (!input) {
      throw new Error(`Campo não encontrado: ${campo}`);
    }
    input.value = valor;
    input.dispatchEvent(new Event('input', { bubbles: true }));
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
