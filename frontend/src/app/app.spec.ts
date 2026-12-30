import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { App } from './app';
import { appConfig } from './app.config';

describe('Roteamento inicial', () => {
  const sessao = '/api/v1/sessao';
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [...appConfig.providers, provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it.each(['/', '/inexistente'])('exibe a página inicial ao acessar %s', async (url) => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);

    fixture.detectChanges();
    const navegacao = router.navigateByUrl(url);
    (await vi.waitFor(() => http.expectOne(sessao))).flush({ papel: 'GESTOR' });
    await navegacao;
    await fixture.whenStable();

    const page = fixture.nativeElement as HTMLElement;
    expect(router.url).toBe('/');
    expect(page.querySelector('h1')?.textContent).toBe('Sistema acadêmico de matrículas');
  });

  it('encaminha o acesso anônimo para a entrada e restaura a tela protegida após autenticar', async () => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    const tela = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    const navegacao = router.navigateByUrl('/matriculas');
    (await vi.waitFor(() => http.expectOne(sessao))).flush(null, {
      status: 401,
      statusText: 'Unauthorized',
    });
    await navegacao;
    fixture.detectChanges();
    expect(router.url).toBe('/entrar');
    expect(tela.querySelector('nav')).toBeNull();

    const preencher = (id: string, valor: string) => {
      const campo = tela.querySelector<HTMLInputElement>(`#${id}`)!;
      campo.value = valor;
      campo.dispatchEvent(new Event('input', { bubbles: true }));
    };
    preencher('usuario', 'gestor');
    preencher('senha', 'senha-de-teste');
    fixture.detectChanges();
    tela.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    const vazio = { status: 204, statusText: 'No Content' };
    http.expectOne(`${sessao}/csrf`).flush(null, vazio);
    const login = await vi.waitFor(() =>
      http.expectOne({ method: 'POST', url: `${sessao}/login` }),
    );
    expect(login.request.body.get('usuario')).toBe('gestor');
    login.flush(null, vazio);
    (await vi.waitFor(() => http.expectOne(`${sessao}/csrf`))).flush(null, vazio);
    (await vi.waitFor(() => http.expectOne(sessao))).flush({ papel: 'GESTOR' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(router.url).toBe('/');
      expect(tela.querySelector('nav')).not.toBeNull();
    });
  });
});
