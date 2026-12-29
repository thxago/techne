import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { App } from './app';
import { appConfig } from './app.config';

describe('Roteamento inicial', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: appConfig.providers,
    });
  });

  it.each(['/', '/inexistente'])('exibe a página inicial ao acessar %s', async (url) => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);

    fixture.detectChanges();
    await router.navigateByUrl(url);
    await fixture.whenStable();

    const page = fixture.nativeElement as HTMLElement;
    expect(router.url).toBe('/');
    expect(page.querySelector('h1')?.textContent).toBe('Sistema acadêmico de matrículas');
  });
});
