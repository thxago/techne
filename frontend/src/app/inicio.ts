import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-inicio',
  imports: [RouterLink],
  template: `
    <header class="titulo-pagina">
      <h1>Sistema acadêmico de matrículas</h1>
      <p>Gerencie os cadastros acadêmicos e acompanhe a situação das matrículas.</p>
    </header>
    <div class="atalhos-inicio">
      <section class="painel">
        <h2>Cadastros</h2>
        <p>Cadastre alunos e organize cursos, disciplinas e turmas antes de matricular.</p>
        <a routerLink="/alunos">Gerenciar alunos</a>
      </section>
      <section class="painel">
        <h2>Matrículas</h2>
        <p>Inicie, confirme, cancele ou consulte matrículas por aluno e por turma.</p>
        <a routerLink="/matriculas">Gerenciar matrículas</a>
      </section>
    </div>
  `,
})
export class Inicio {}
