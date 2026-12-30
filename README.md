# Sistema acadêmico de matrículas

Sistema modular em Java 21 e Spring Boot 4.2.1, com API REST de cadastros e matrículas, frontend Angular 22.3 e persistência no PostgreSQL. O RabbitMQ ainda não é necessário para iniciar a aplicação.

## Executar e testar

Use JDK 21 (configure `JAVA_HOME`), Node.js 22.24.0 (`frontend/.nvmrc`) e npm 11.21.3 (`frontend/package.json`). O Maven Wrapper baixa o Maven 3.9.16; não é necessário instalar o Maven separadamente.

Na raiz do projeto, com o Docker em execução:

```sh
cd backend
./mvnw verify
```

Os testes de integração iniciam um PostgreSQL 17.12 isolado via Testcontainers, sem exigir um banco ou credenciais locais. Exercitam cadastros, matrículas, Swagger e o endpoint de saúde por HTTP, incluindo transações independentes disputando a última vaga, a mesma matrícula e uma redução de capacidade.

Para executar o JAR, use um banco PostgreSQL existente ou inicie um para desenvolvimento. Exemplo em Bash, dentro de `backend/`:

```bash
export SPRING_DATASOURCE_USERNAME=matriculas
read -rsp 'Senha do PostgreSQL de desenvolvimento: ' SPRING_DATASOURCE_PASSWORD
printf '\n'
export SPRING_DATASOURCE_PASSWORD
POSTGRES_PASSWORD="$SPRING_DATASOURCE_PASSWORD" docker run -d --rm \
  --name matriculas-postgres -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=matriculas -e POSTGRES_USER=matriculas -e POSTGRES_PASSWORD \
  -v matriculas-pgdata:/var/lib/postgresql/data postgres:17.12
```

Quando `docker exec matriculas-postgres pg_isready -h 127.0.0.1 -d matriculas` indicar que o PostgreSQL aceita conexões, inicie a aplicação:

```sh
java -jar app/target/matriculas.jar
```

Com o JAR em execução, acesse <http://localhost:8080/actuator/health>. Para encerrar o banco de desenvolvimento, use `docker stop matriculas-postgres`; o volume conserva os dados.

Em outro terminal, na raiz:

```sh
cd frontend
npm ci
npm run build
npm test
npm start
```

O build gera `frontend/dist/frontend/browser/`, o teste de roteamento é não interativo e o servidor de desenvolvimento fica em <http://localhost:4200>.

## Configuração por ambiente

O backend usa o binding nativo do Spring Boot para sobrescrever `backend/app/src/main/resources/application.yml`.

| Variáveis | Uso |
| --- | --- |
| `SERVER_PORT` | Porta HTTP do backend, padrão `8080`. |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Conexão do PostgreSQL. A URL padrão é `jdbc:postgresql://localhost:5432/matriculas`; forneça usuário e senha no ambiente. |
| `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME`, `SPRING_RABBITMQ_PASSWORD` | Conexão do RabbitMQ, a ser habilitada na mensageria. O YAML só define host e porta locais. |

Forneça as credenciais pelo ambiente de execução, sem gravá-las no repositório. Para alterar a porta do frontend em desenvolvimento, use `npm start -- --port 4300`.

## API de cadastros

Com o backend em execução, acesse o [Swagger UI](http://localhost:8080/swagger-ui.html) ou a [especificação OpenAPI](http://localhost:8080/v3/api-docs). As coleções `/api/v1/alunos`, `/api/v1/cursos`, `/api/v1/disciplinas` e `/api/v1/turmas` aceitam `GET` (lista) e `POST` (`201`, corpo JSON e cabeçalho `Location`). Nos endereços `/{id}`, `GET` e `PUT` retornam `200`, e `DELETE` retorna `204`.

Disciplinas recebem `cursoId`; turmas recebem `disciplinaId`, `codigo`, `capacidade` e `status` (`ABERTA` ou `FECHADA`). Use `PUT` com todos os campos para fechar ou reabrir uma turma. A edição não altera o estado das matrículas e não permite reduzir a capacidade abaixo da quantidade confirmada.

Os erros usam `application/problem+json`. O código `ENTRADA_INVALIDA` (`400`) inclui `fieldErrors` com `field` e `message`. Um cadastro ou vínculo inexistente retorna `RECURSO_NAO_ENCONTRADO` (`404`). `CONFLITO_INTEGRIDADE` e `CAPACIDADE_INSUFICIENTE` retornam `409` sem aplicar a mudança.

## API de matrículas

| Rota (prefixo `/api/v1`) | Resultado |
| --- | --- |
| `POST /matriculas` com `alunoId` e `turmaId` | `201` com `Location` e matrícula `PENDENTE`, sem reservar vaga. |
| `GET /matriculas/{id}` | `200` com `id`, `alunoId`, `turmaId` e `status`. |
| `POST /matriculas/{id}/confirmacao` | `200` com estado `CONFIRMADA`. A turma precisa estar aberta e ter vaga. |
| `POST /matriculas/{id}/cancelamento` | `200` com estado `CANCELADA`, inclusive se a turma estiver fechada. |
| `GET /alunos/{id}/matriculas` e `GET /turmas/{id}/matriculas` | `200` com todos os estados, inclusive lista vazia, ou `404` se o cadastro pai não existir. |

Só matrículas `CONFIRMADA` ocupam vaga; cancelar uma pendente não libera vaga. Repetir uma confirmação ou um cancelamento já efetivado retorna o estado atual sem outra transição. Turma fechada, lotação, duplicidade (inclusive após cancelamento) e tentativa de confirmar uma matrícula cancelada retornam `409` com os códigos `TURMA_FECHADA`, `SEM_VAGAS`, `MATRICULA_DUPLICADA` e `TRANSICAO_INVALIDA`, respectivamente.

## Persistência acadêmica

O módulo `academico` é dono do esquema e das migrations em `db/migration/academico`. O Flyway cria o esquema e mantém o histórico nele; a conexão precisa de permissão para criá-lo na primeira inicialização. O Hibernate apenas valida o esquema. O mapeamento XML mantém as classes de domínio independentes de JPA. A auditoria terá esquema, migrations e histórico próprios, sem chaves estrangeiras entre contextos.

O PostgreSQL impede a exclusão de registros referenciados e rejeita um segundo vínculo para o mesmo aluno e turma, inclusive após cancelamento. A restrição única indexa as consultas por aluno; o índice `(turma_id, status)` cobre buscas por turma e a contagem de `CONFIRMADA`.

As escritas de matrícula e as alterações da turma usam `TurmaRepository.findByIdForUpdate` na mesma linha de turma, em transações `READ COMMITTED`. Para confirmar ou cancelar, o serviço consulta apenas o ID da turma antes de bloqueá-la e só depois carrega a matrícula. Assim, quem espera o bloqueio enxerga o estado confirmado pela transação anterior antes de decidir. Vagas ocupadas são contadas no banco, sem contador separado. O domínio distingue mudanças efetivas de repetições; a publicação de eventos será ligada a essas mudanças futuramente.

## Fronteiras da arquitetura

Escolhi um **monólito modular** para ter um único processo Spring Boot para operar sem abrir mão de fronteiras verificáveis no build.

- `backend/academico`: dono dos cadastros, matrículas e vagas. `controller` e `dto` formam a borda HTTP; `application` coordena casos de uso e transações; `domain` contém as regras; `persistence` implementa o acesso a dados.
- `backend/auditoria`: dono do histórico que será alimentado por eventos. Não conhece serviços ou tabelas acadêmicas; o contexto acadêmico também não conhece serviços ou tabelas de auditoria.
- `backend/app`: ponto de entrada. Importa explicitamente a configuração Spring de cada contexto, sem implementar regras de negócio.

O Maven Enforcer proíbe dependências diretas e transitivas entre os dois módulos de negócio. Quando a mensageria for ligada, a comunicação entre contextos ocorrerá exclusivamente por eventos versionados no RabbitMQ; compartilhar um processo não autoriza chamadas ou acesso aos dados do outro contexto.