# Sistema acadêmico de matrículas

Cadastre alunos, cursos, disciplinas e turmas, confirme ou cancele matrículas e consulte seus estados por aluno ou turma. O PostgreSQL protege a disputa por vagas, e o RabbitMQ entrega as mudanças a um histórico de auditoria assíncrono. API e auditoria compartilham um processo Spring Boot para simplificar a operação, mas mantêm regras, tabelas e migrations separadas.

[Executar com Docker Compose](#executar-com-docker-compose) · [Acesso](#sessão-e-permissões) · [Testes automatizados](#testes-automatizados) · [Demonstração](#roteiro-de-validação-ponta-a-ponta) · [Arquitetura](docs/arquitetura.md)

## Tecnologias e organização

| Área | Tecnologias |
| --- | --- |
| API | Java 21, Spring Boot 4.2.1, Spring Security, Maven Wrapper, Spring Data JPA/Hibernate e springdoc OpenAPI. |
| Dados e eventos | PostgreSQL 17.12, Flyway e RabbitMQ 4.3.8. |
| Interface e execução | Angular 22.3, TypeScript 6, Nginx e Docker Compose. |
| Validação e operação | JUnit, Testcontainers, Vitest, GitHub Actions, Spring Boot Actuator, Micrometer e OpenTelemetry com Jaeger opcional. |

- [`backend/academico`](backend/academico): API, regras de cadastros e matrículas, persistência e publicação pela outbox.
- [`backend/auditoria`](backend/auditoria): consumo dos eventos e histórico, sem consultar os cadastros.
- [`backend/app`](backend/app): ponto de entrada, composição dos módulos, observabilidade e testes de integração.
- [`frontend`](frontend): telas Angular e configurações do proxy; [`compose.yaml`](compose.yaml) integra os quatro serviços.

## Executar com Docker Compose

Use Docker com BuildKit e Docker Compose 2.20 ou superior (`docker compose version`). Não é necessário instalar Java, Node.js ou Maven no host. Na raiz do clone:

```sh
cp .env.example .env
docker compose config --quiet
docker compose up --build -d --wait
```

O [`.env.example`](.env.example) contém apenas valores para desenvolvimento. Se já tiver `.env` de uma versão anterior, acrescente `MATRICULAS_SENHA_GESTOR` e `MATRICULAS_SENHA_CONSULTA` sem trocar as credenciais existentes dos volumes. Não versione seu `.env`. Os builds usam o Maven Wrapper e o `package-lock.json`; as imagens-base são fixadas por versão e digest.

| Acesso local | URL padrão |
| --- | --- |
| Frontend | <http://localhost:4200> |
| API pelo proxy do frontend | <http://localhost:4200/api/v1/alunos> |
| API direta | <http://localhost:8080/api/v1/alunos> |
| Swagger UI e OpenAPI | <http://localhost:8080/swagger-ui.html> e <http://localhost:8080/v3/api-docs> |
| Prontidão, liveness e diagnóstico | <http://localhost:8080/actuator/health/readiness>, <http://localhost:8080/actuator/health/liveness> e <http://localhost:8080/actuator/health> |

Apenas frontend e backend publicam portas, ambas em `127.0.0.1`. Se `4200` ou `8080` estiver em uso, altere `FRONTEND_PORT` ou `BACKEND_PORT` em `.env`. PostgreSQL e RabbitMQ ficam na rede interna; não é preciso criar usuários, schemas ou filas manualmente. O Flyway aplica as migrations de `academico` e `auditoria` ao iniciar o backend, e este declara a topologia do RabbitMQ.

O backend aguarda o PostgreSQL saudável; o frontend aguarda a prontidão do backend. O Compose também verifica o RabbitMQ, mas ele não faz parte da prontidão da API: se cair com a aplicação em execução, a outbox continua recebendo eventos. `up --wait` valida a saúde do stack completo.

Para consultar o estado do stack ou acompanhar os logs da API:

```sh
docker compose ps
docker compose logs -f backend
```

Para conferir a auditoria e as filas sem publicar portas do PostgreSQL ou do RabbitMQ:

```sh
docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT matricula_id, event_id, event_type, status, correlation_id FROM auditoria.eventos_matricula ORDER BY ocorrido_em DESC LIMIT 10"'
docker compose exec -T rabbitmq gosu rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged
```

Encerre com `docker compose down`, sem `-v`, para preservar os volumes `postgres-data` e `rabbitmq-data`. Suba novamente com `docker compose up -d --wait` no mesmo projeto Compose. Esses volumes são separados dos do modo manual abaixo. As credenciais de inicialização não são reaplicadas a volumes existentes.

## Testes automatizados

Use JDK 21 (configure `JAVA_HOME`), Node.js 22.24.0 (`frontend/.nvmrc`) e npm 11.21.3 (`frontend/package.json`). O Maven Wrapper baixa o Maven 3.9.16; não é necessário instalar o Maven separadamente.

Na raiz do projeto, com o Docker em execução:

```sh
(cd backend && ./mvnw verify)
(cd frontend && npm ci && npm run build && npm test && npm run format:check)
```

O `verify` roda os testes unitários e os de integração. O Testcontainers inicia PostgreSQL 17.12 e RabbitMQ 4.3.8 isolados, sem depender de serviços ou credenciais locais. Os testes verificam migrations, autorização, CSRF, filtros, transição entre páginas e concorrência com requisições que disputam um bloqueio real do PostgreSQL. Conferem o estado final das matrículas e a unicidade do evento de confirmação na outbox. A suíte de mensageria cobre rollback, indisponibilidade e recuperação do broker, reentrega, retries, DLQ e encadeamento dos spans sem um coletor externo.

O build do frontend gera `frontend/dist/frontend/browser/`. O `npm test` roda sem modo de observação e cobre login, navegação, formulários, paginação, estados e conflitos. Em pull requests, o [workflow de validação](.github/workflows/validacao.yaml) roda o mesmo Maven `verify` e os checks do Angular em dois jobs. Uma falha em qualquer comando reprova seu job. Não há agendamento nem deploy.

## Desenvolvimento sem os containers de aplicação

Use os mesmos pré-requisitos dos testes. O `./mvnw verify` gera `backend/app/target/matriculas.jar`. Para executá-lo, use PostgreSQL e RabbitMQ existentes ou inicie os dois para desenvolvimento. Encerre o Compose completo antes de usar as mesmas portas HTTP neste modo. Exemplo em Bash, dentro de `backend/`:

```bash
export SPRING_DATASOURCE_USERNAME=matriculas
read -rsp 'Senha do PostgreSQL de desenvolvimento: ' SPRING_DATASOURCE_PASSWORD
printf '\n'
export SPRING_DATASOURCE_PASSWORD
POSTGRES_PASSWORD="$SPRING_DATASOURCE_PASSWORD" docker run -d --rm \
  --name matriculas-postgres -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=matriculas -e POSTGRES_USER=matriculas -e POSTGRES_PASSWORD \
  -v matriculas-pgdata:/var/lib/postgresql/data postgres:17.12

export SPRING_RABBITMQ_USERNAME=matriculas
read -rsp 'Senha do RabbitMQ de desenvolvimento: ' SPRING_RABBITMQ_PASSWORD
printf '\n'
export SPRING_RABBITMQ_PASSWORD
RABBITMQ_DEFAULT_USER="$SPRING_RABBITMQ_USERNAME" \
RABBITMQ_DEFAULT_PASS="$SPRING_RABBITMQ_PASSWORD" docker run -d --rm \
  --name matriculas-rabbitmq --hostname matriculas-rabbitmq \
  -p 127.0.0.1:5672:5672 -p 127.0.0.1:15672:15672 \
  -e RABBITMQ_DEFAULT_USER -e RABBITMQ_DEFAULT_PASS \
  -v matriculas-rabbitdata:/var/lib/rabbitmq rabbitmq:4.3.8-management
```

Execute os dois comandos de diagnóstico até que ambos retornem sucesso. Defina as senhas de sessão e execute o JAR no mesmo terminal Bash:

```bash
docker exec matriculas-postgres pg_isready -h 127.0.0.1 -U matriculas -d matriculas
docker exec matriculas-rabbitmq gosu rabbitmq rabbitmq-diagnostics -q check_port_connectivity
read -rsp 'Senha do usuário gestor: ' MATRICULAS_SENHA_GESTOR
printf '\n'
read -rsp 'Senha do usuário consulta: ' MATRICULAS_SENHA_CONSULTA
printf '\n'
export MATRICULAS_SENHA_GESTOR MATRICULAS_SENHA_CONSULTA
java -jar app/target/matriculas.jar
```

Com o JAR em execução, confira a prontidão em <http://localhost:8080/actuator/health/readiness>. No painel <http://localhost:15672>, use o usuário e a senha de desenvolvimento definidos para o RabbitMQ.

Em outro terminal, na raiz (execute `npm ci` se ainda não instalou as dependências):

```sh
cd frontend
npm start
```

Com o backend na porta `8080`, acesse <http://localhost:4200>: o Angular encaminha `/api/v1` pelo `frontend/proxy.conf.json`. Para encerrar, pare o frontend e o JAR e execute `docker stop matriculas-rabbitmq matriculas-postgres`; os volumes conservam os dados. Ao reutilizá-los, use as credenciais com as quais foram inicializados.

## Configuração por ambiente

O backend usa o binding nativo do Spring Boot para sobrescrever `backend/app/src/main/resources/application.yml`.

| Variáveis | Uso |
| --- | --- |
| `SERVER_PORT` | Porta HTTP do backend, padrão `8080`. |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Conexão do PostgreSQL. A URL padrão é `jdbc:postgresql://localhost:5432/matriculas`; forneça usuário e senha no ambiente. |
| `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME`, `SPRING_RABBITMQ_PASSWORD` | Conexão do RabbitMQ, por padrão em `localhost:5672`. Forneça usuário e senha no ambiente. |
| `MATRICULAS_SENHA_GESTOR`, `MATRICULAS_SENHA_CONSULTA` | Senhas obrigatórias das contas `gestor` e `consulta`. No Compose de avaliação, vêm de `.env`; no JAR, defina no ambiente. |

Forneça as credenciais pelo ambiente de execução, sem gravá-las no repositório. Para alterar a porta do frontend em desenvolvimento, use `npm start -- --port 4300`.

## Sessão e permissões

Abra o frontend e entre com um dos usuários abaixo. Use a senha correspondente a `MATRICULAS_SENHA_GESTOR` ou `MATRICULAS_SENHA_CONSULTA`; numa instalação que usa o exemplo sem mudanças, as duas senhas estão no [`.env.example`](.env.example).

| Usuário | Papel | Permissões |
| --- | --- | --- |
| `gestor` | `GESTOR` | Consultar, criar, editar e excluir cadastros; criar, confirmar e cancelar matrículas. |
| `consulta` | `CONSULTA` | Consultar cadastros e matrículas, sem ações de escrita. |

A sessão fica no servidor, expira após 30 minutos de inatividade e é invalidada ao sair. Sessão ausente ou expirada retorna `401 AUTENTICACAO_NECESSARIA`; falta de permissão ou token CSRF inválido retorna `403 ACESSO_NEGADO` para uma sessão autenticada. Swagger, OpenAPI, health e métricas continuam acessíveis diretamente pelo backend no ambiente local.

Para clientes HTTP, mantenha o mesmo jar de cookies durante o fluxo:

1. `GET /api/v1/sessao/csrf` devolve `204` e o cookie `XSRF-TOKEN` se ainda não existir.
2. `POST /api/v1/sessao/login` recebe `usuario` e `senha` como `application/x-www-form-urlencoded`, com o valor do cookie `XSRF-TOKEN` no cabeçalho `X-XSRF-TOKEN`. O sucesso é `204` com cookie `JSESSIONID`; credenciais inválidas retornam `401 CREDENCIAIS_INVALIDAS`.
3. Leia `/sessao/csrf` de novo, pois o login invalida o token anterior. Envie o novo `X-XSRF-TOKEN` nas escritas. `GET /api/v1/sessao` retorna o `papel`; `POST /api/v1/sessao/logout`, com CSRF, retorna `204`.

Para testar no Swagger, entre antes no frontend usando o mesmo hostname (não misture `localhost` e `127.0.0.1`). O navegador envia `JSESSIONID`; para operações de escrita, informe o valor atual de `XSRF-TOKEN` na autorização `CSRF` do Swagger. Use TLS e `SERVER_SERVLET_SESSION_COOKIE_SECURE=true` se publicar fora do ambiente local.

## Interface acadêmica

Use o menu **Alunos**, **Cursos**, **Disciplinas** e **Turmas** para cadastrar e consultar registros. Para criar uma disciplina, selecione um curso já cadastrado. Para criar uma turma, selecione uma disciplina e informe a capacidade e o estado. A lista permite editar e excluir; exclusões pedem confirmação e a API informa se ainda há registros vinculados.

Em **Matrículas**, como gestor, escolha um aluno e uma turma e clique em **Criar matrícula**. A tela exibe a matrícula pendente e as ações disponíveis. Use **Consultar matrículas** para listar por aluno ou turma, com filtro por estado e navegação **Anterior**/**Próxima**. Se a confirmação falhar por lotação, turma fechada ou mudança concorrente, a interface mostra o conflito e relê a consulta aplicável. O estado mostrado vem da API: a interface não reserva vagas nem confirma antes da resposta.

O frontend usa o mesmo endereço relativo `/api/v1` em desenvolvimento e em produção. O `frontend/nginx.conf` serve o build, mantém as rotas diretas do Angular e encaminha `/api/v1` para o serviço `backend:8080` na rede do Compose.

## API de cadastros

Com o backend em execução, acesse o [Swagger UI](http://localhost:8080/swagger-ui.html) ou a [especificação OpenAPI](http://localhost:8080/v3/api-docs). As coleções `/api/v1/alunos`, `/api/v1/cursos`, `/api/v1/disciplinas` e `/api/v1/turmas` aceitam `GET` (lista) e `POST` (`201`, corpo JSON e cabeçalho `Location`). Nos endereços `/{id}`, `GET` e `PUT` retornam `200`, e `DELETE` retorna `204`.

Disciplinas recebem `cursoId`; turmas recebem `disciplinaId`, `codigo`, `capacidade` e `status` (`ABERTA` ou `FECHADA`). Use `PUT` com todos os campos para fechar ou reabrir uma turma. A edição não altera o estado das matrículas e não permite reduzir a capacidade abaixo da quantidade confirmada.

Os erros usam `application/problem+json` e incluem `correlationId`. O código `ENTRADA_INVALIDA` (`400`) inclui `fieldErrors` com `field` e `message`. Um cadastro ou vínculo inexistente retorna `RECURSO_NAO_ENCONTRADO` (`404`). `CONFLITO_INTEGRIDADE` e `CAPACIDADE_INSUFICIENTE` retornam `409` sem aplicar a mudança. Uma falha ao obter conexão com o banco retorna `503` (`BANCO_INDISPONIVEL`).

## API de matrículas

| Rota (prefixo `/api/v1`) | Resultado |
| --- | --- |
| `POST /matriculas` com `alunoId` e `turmaId` | Em turma aberta, `201` com `Location` e matrícula `PENDENTE`, sem reservar vaga. |
| `GET /matriculas/{id}` | `200` com `id`, `alunoId`, `turmaId` e `status`. |
| `POST /matriculas/{id}/confirmacao` | `200` com estado `CONFIRMADA`. Para sair de `PENDENTE`, a turma precisa estar aberta e ter vaga. |
| `POST /matriculas/{id}/cancelamento` | `200` com estado `CANCELADA`, inclusive se a turma estiver fechada. |
| `GET /alunos/{id}/matriculas` e `GET /turmas/{id}/matriculas` | `200` com uma lista paginada, inclusive vazia, ou `404` se o cadastro pai não existir. |

Essas duas consultas aceitam `pagina` de `0` a `100000` (padrão `0`), `tamanho` de `1` a `100` (padrão `20`) e `status` opcional (`PENDENTE`, `CONFIRMADA` ou `CANCELADA`). Exemplo: `GET /api/v1/turmas/2/matriculas?pagina=0&tamanho=10&status=PENDENTE`. A resposta é um array ordenado por ID crescente. Leia `X-Tem-Proxima-Pagina` para saber se pode avançar. A ordenação não muda numa lista estável; a paginação por deslocamento não garante uma fotografia entre requisições se a lista mudar. Valores inválidos retornam `400 ENTRADA_INVALIDA`.

Só matrículas `CONFIRMADA` ocupam vaga; cancelar uma pendente não libera vaga. Repetir uma confirmação ou um cancelamento já efetivado retorna o estado atual sem outra transição. Turma fechada, lotação, duplicidade (inclusive após cancelamento) e tentativa de confirmar uma matrícula cancelada retornam `409` com os códigos `TURMA_FECHADA`, `SEM_VAGAS`, `MATRICULA_DUPLICADA` e `TRANSICAO_INVALIDA`, respectivamente.

## Persistência acadêmica

`matriculas` é o banco de dados padrão, não um esquema. O módulo `academico` é dono do esquema e das migrations em `db/migration/academico`. O módulo `auditoria` mantém suas migrations em `db/migration/auditoria`. O Flyway cria os dois esquemas e mantém um histórico de migração em cada um; a mesma conexão atende aos dois e precisa de permissão para criá-los na primeira inicialização. Não há chaves estrangeiras entre contextos. O Hibernate apenas valida o esquema acadêmico. O mapeamento XML mantém as classes de domínio independentes de JPA.

O PostgreSQL impede a exclusão de registros referenciados e rejeita um segundo vínculo para o mesmo aluno e turma, inclusive após cancelamento. A restrição única indexa as consultas por aluno; o índice `(turma_id, status)` cobre buscas por turma e a contagem de `CONFIRMADA`.

As escritas de matrícula e as alterações da turma usam `TurmaRepository.findByIdForUpdate` na mesma linha de turma, em transações `READ COMMITTED`. Para confirmar ou cancelar, o serviço consulta apenas o ID da turma antes de bloqueá-la e só depois carrega a matrícula. Assim, quem espera o bloqueio enxerga o estado confirmado pela transação anterior antes de decidir. Vagas ocupadas são contadas no banco, sem contador separado. Somente a criação e mudanças efetivas de estado registram eventos na mesma transação da matrícula.

Duas matrículas diferentes disputando a última vaga resultam em `200` e `409 SEM_VAGAS`; quem perde permanece pendente. Duas confirmações simultâneas da mesma matrícula retornam o mesmo estado confirmado, mas gravam um só evento de confirmação. A unicidade do par aluno/turma não protege a capacidade: para isso, as operações que disputam vagas precisam usar o mesmo bloqueio.

## Eventos e auditoria

As mensagens são JSON UTF-8 persistente, publicadas na exchange durável `matriculas.eventos` (topic). A fila durável `auditoria.matriculas.v1` se inscreve nas seguintes chaves:

| `eventType` | `status` | Chave de roteamento |
| --- | --- | --- |
| `MatriculaCriada` | `PENDENTE` | `matricula.criada.v1` |
| `MatriculaConfirmada` | `CONFIRMADA` | `matricula.confirmada.v1` |
| `MatriculaCancelada` | `CANCELADA` | `matricula.cancelada.v1` |

```json
{
  "eventId": "3ed94355-ffc5-42ed-9273-906b15007710",
  "eventType": "MatriculaConfirmada",
  "version": 1,
  "occurredAt": "2026-12-30T14:00:00Z",
  "matriculaId": 81,
  "alunoId": 15,
  "turmaId": 4,
  "status": "CONFIRMADA",
  "correlationId": "3ed94355-ffc5-42ed-9273-906b15007710"
}
```

O evento usa IDs técnicos, sem nomes ou e-mails. `eventId` também é o `message_id` AMQP. A mensagem propaga o `correlationId` válido da requisição ou, para chamadas internas sem esse contexto, usa o próprio `eventId`. Os logs de publicação e consumo registram esses IDs, sem imprimir o corpo.

O despachante roda fora da transação de negócio, a cada segundo por padrão, e reivindica uma linha por transação com `FOR UPDATE SKIP LOCKED`. Assim, instâncias concorrentes não reivindicam a mesma linha enquanto o envio está em curso. A outbox só marca `enviado_em` após o ACK correlacionado do RabbitMQ e sem retorno por falta de rota. Falhas preservam o evento e reagendam o envio com intervalo exponencial de 1 a 60 segundos. A API pode continuar gravando matrículas quando apenas o broker está fora do ar.

A entrega é **pelo menos uma vez**: uma interrupção após o ACK do broker e antes do commit na outbox pode repetir o envio com o mesmo ID. O ACK do broker não prova consumo. A auditoria valida o contrato e insere no próprio histórico com `event_id` único, sem consultar os cadastros. O consumidor confirma a mensagem somente após o commit. A auditoria é eventualmente consistente; eventos tardios são acrescentados ao histórico, sem alterar matrículas.

### Inspecionar e reprocessar falhas

**Publicação.** No PostgreSQL, liste os eventos pendentes e o último motivo da falha. Depois de corrigir a conexão ou o roteamento, antecipe a próxima tentativa para o ID desejado. Não altere o corpo nem o ID e não limpe `enviado_em` de um evento já publicado.

```sql
SELECT event_id, correlation_id, routing_key, tentativas, ultimo_erro, proxima_tentativa_em
FROM academico.outbox_matriculas
WHERE enviado_em IS NULL
ORDER BY proxima_tentativa_em;

UPDATE academico.outbox_matriculas
SET proxima_tentativa_em = clock_timestamp()
WHERE event_id = '3ed94355-ffc5-42ed-9273-906b15007710' AND enviado_em IS NULL;
```

**Consumo.** O consumidor faz até três tentativas para falhas transitórias, com esperas de 200 e 400 ms. Mensagens inválidas ou com tentativas esgotadas são rejeitadas sem requeue e seguem pela exchange `auditoria.falhas`, chave `matricula.falha.v1`, para `auditoria.matriculas.dlq`. Confira o `x-death` (origem, rota e motivo) no painel do RabbitMQ com requeue habilitado. No Compose, consulte a API de gerenciamento de dentro do backend, usando as credenciais do ambiente do container e sem publicar a porta:

```sh
docker compose exec -T backend sh -c '
  curl -fsS -u "$SPRING_RABBITMQ_USERNAME:$SPRING_RABBITMQ_PASSWORD" \
    -H "Content-Type: application/json" --data-binary @- \
    http://rabbitmq:15672/api/queues/%2F/auditoria.matriculas.dlq/get
' <<'JSON'
{"count":1,"ackmode":"ack_requeue_true","encoding":"auto"}
JSON
```

Esse comando devolve a entrega à fila; `[]` indica que não havia uma mensagem pronta para leitura. Não reenvie mensagens fora do contrato v1.

Para reprocessar um evento válido após corrigir a causa, use um cliente AMQP:

1. Leia da DLQ com `basic.get` e confirmação manual (`autoAck=false`). Mantenha a entrega original pendente.
2. Republique na exchange de eventos com a chave original da tabela, o corpo original, `message_id` e `correlation_id` originais, `content_type=application/json`, `delivery_mode=2` e `mandatory=true`. Preserve `traceparent` se presente. Aguarde o ACK do broker e verifique que não houve `basic.return`.
3. Consulte `SELECT * FROM auditoria.eventos_matricula WHERE event_id = '3ed94355-ffc5-42ed-9273-906b15007710';` com o ID real e confira os dados do evento. Só após verificar o histórico confirme a entrega original da DLQ com `basic.ack`. Se não conseguir verificar, devolva a entrega original à DLQ com `basic.nack` e `requeue=true` e investigue antes de repetir.

O teste `MensageriaMatriculasTest` reproduz ambos os reprocessamentos com PostgreSQL e RabbitMQ reais.

## Observabilidade e operação

Envie `X-Correlation-ID` para acompanhar uma operação da API até a auditoria. O valor deve ocorrer uma única vez e ter de 1 a 128 caracteres dentre `A-Z`, `a-z`, `0-9`, `.`, `_` e `-`. Se faltar ou for inválido, a API gera um UUID. A resposta devolve o valor adotado em `X-Correlation-ID` e, nos erros padronizados, em `correlationId`. Use somente identificadores técnicos, nunca credenciais ou dados pessoais.

Os logs são JSON por padrão, com `@timestamp`, `level` e `module` (`app`, `academico` ou `auditoria`). Nas requisições e eventos, use `correlationId` para juntar os registros; use `eventId` para distinguir eventos ou encontrar as tentativas de um mesmo evento. Os registros de mudança de matrícula só são emitidos após o commit. Os logs operacionais não incluem corpos de requisição, payloads de eventos, nomes ou e-mails. A saída JSON omite stack traces, que poderiam carregar valores de entrada ou dados de conexão.

| Endpoint no backend (`http://localhost:8080`) | Uso |
| --- | --- |
| `GET /actuator/health/liveness` | Estado do processo; não consulta PostgreSQL ou RabbitMQ. |
| `GET /actuator/health/readiness` | Prontidão da API; responde `503` se o PostgreSQL não estiver disponível. Não depende do RabbitMQ. |
| `GET /actuator/health` | Diagnóstico agregado, com o estado de `db` e `rabbit`, sem detalhes de conexão. Se apenas `rabbit` estiver `DOWN`, retorna `503`, mas a readiness fica `UP` e a API continua gravando na outbox. Não use este endpoint para retirar a API de operação. |
| `GET /actuator/metrics` e `GET /actuator/metrics/{nome}` | Lista e consulta de métricas do Micrometer. Use `tag=chave:valor` para filtrar. |

Mantenha o Actuator na rede de operação. O proxy do frontend encaminha `/api/v1`, não `/actuator`.

| Métrica | Leitura |
| --- | --- |
| `http.server.requests` | `COUNT` mede o volume; `TOTAL_TIME` e `MAX` medem latência em segundos. Filtre por `method`, `status` e pelo **molde** da rota em `uri`, não pela URL com um ID. |
| `matriculas.confirmacoes` | Confirmações efetivas, após commit. Repetir uma confirmação ou fazer rollback não incrementa o contador. |
| `matriculas.conflitos` | Respostas `409` por regra de matrícula, filtráveis por `motivo`, por exemplo `SEM_VAGAS`. |
| `matriculas.mensageria.falhas` | Falhas por `etapa` e `motivo`: tentativas de publicação malsucedidas ou entregas rejeitadas no consumo. Um retry de consumo que termina com sucesso não conta como rejeição. |
| `matriculas.outbox.pendentes` | Quantidade de eventos ainda não marcados como enviados, inclusive os reagendados. Leitura indisponível quando o banco cai; não equivale a uma fila vazia. |

```sh
api=http://localhost:8080
curl -sS "$api/actuator/health/readiness"
curl -sS "$api/actuator/metrics/matriculas.confirmacoes"
curl -sS "$api/actuator/metrics/matriculas.conflitos?tag=motivo:SEM_VAGAS"
curl -sS "$api/actuator/metrics/matriculas.mensageria.falhas?tag=etapa:publicacao"
curl -sS "$api/actuator/metrics/matriculas.outbox.pendentes"
curl -sS -G "$api/actuator/metrics/http.server.requests" \
  --data-urlencode 'tag=method:POST' --data-urlencode 'tag=status:409' \
  --data-urlencode 'tag=uri:/api/v1/matriculas/{id}/confirmacao'
```

As séries de falhas, conflitos e HTTP aparecem depois da primeira ocorrência correspondente; antes disso, uma consulta filtrada pode retornar `404`. Os contadores reiniciam com o processo e não usam IDs como tags.

**Diagnosticar um `409`.** No frontend, entre como `gestor`. Em uma turma aberta com capacidade 1, confirme a primeira matrícula e tente confirmar uma segunda pendente. Na aba **Rede** do navegador, abra a resposta `409`, leia o `code` no problema e procure o `X-Correlation-ID` nos logs JSON. Confira `matriculas.conflitos` para o motivo correspondente: `SEM_VAGAS` mantém a matrícula pendente, sem gerar um evento de confirmação.

**Publicação atrasada.** Confira `components.rabbit.status` no diagnóstico, a contagem de `matriculas.outbox.pendentes` e o contador da etapa `publicacao`. Procure o `correlationId` ou `eventId` no log `Publicacao da outbox reagendada`; `motivo` diferencia falta de rota, NACK, expiração e falha de envio. Use a [consulta da outbox](#inspecionar-e-reprocessar-falhas) para conferir a próxima tentativa e confirme que o mesmo `eventId` foi publicado e consumido após a recuperação.

**Mensagem na DLQ.** Compare `message_id` e `correlation_id` da entrega com `eventId` e `correlationId` no log `Entrega de matricula rejeitada para DLQ`. Consulte `matriculas.mensageria.falhas?tag=etapa:consumo` para separar `EVENTO_INVALIDO` de `FALHA_PERSISTENCIA`. Confira `x-death` sem remover a entrega e siga o [procedimento de reprocessamento](#inspecionar-e-reprocessar-falhas) somente se o envelope for válido e a causa estiver corrigida.

### Tracing com OpenTelemetry

O Compose padrão não exporta spans. Para coletar e visualizar localmente, aplique o overlay na raiz, com o `.env` já criado:

```sh
docker compose -f compose.yaml -f compose.tracing.yaml up --build -d --wait
```

Crie ou confirme uma matrícula. Em <http://localhost:16686>, escolha o serviço `matriculas` e busque a requisição. Após a publicação, o mesmo trace contém o span HTTP, `matriculas.publicar` e `matriculas.consumir`. O Jaeger é o coletor OTLP e a interface de consulta; os spans ficam em memória. Só a interface publica porta no host (`JAEGER_PORT`, se precisar alterar), não o receptor OTLP.

O `traceparent` W3C passa pela outbox e pelo cabeçalho AMQP, inclusive quando há uma nova tentativa de publicação. O tracing não inclui corpo, URL bruta, cookies, nomes, e-mails ou baggage. Logs com `correlationId` e `eventId` continuam disponíveis sem tracing. Para encerrar sem apagar os dados, use `docker compose -f compose.yaml -f compose.tracing.yaml down`.

## Roteiro de validação ponta a ponta

1. Suba o [ambiente Docker Compose](#executar-com-docker-compose) e confira os quatro serviços saudáveis em `docker compose ps`. Abra o frontend, entre como [`gestor`](#sessão-e-permissões) e confira o Swagger e a URL de prontidão.
2. Na interface, cadastre um curso, uma disciplina vinculada a ele, uma turma aberta com capacidade 1 e dois alunos fictícios, Ana e Bia. Confira os registros nas listas. Cadastre um aluno avulso, edite seu nome, exclua-o e confira que saiu da lista. Tente excluir o curso vinculado à disciplina: a interface deve informar o conflito e manter o curso.
3. Em **Matrículas**, inicie uma matrícula para cada aluno e consulte pela turma. Ambas devem estar pendentes. Confirme a de Ana e tente confirmar a de Bia: o conflito `SEM_VAGAS` deve deixar Bia pendente e Ana como a única confirmada.
4. Cancele a matrícula de Ana e confirme a de Bia. Consulte pelos dois alunos e pela turma: Ana está cancelada e Bia confirmada. Filtre a turma por **Confirmada** para ver só Bia. Tente criar outra matrícula para Ana na mesma turma: a API deve retornar `MATRICULA_DUPLICADA`, mesmo após o cancelamento.
5. Use a [consulta de auditoria](#executar-com-docker-compose) para conferir dois eventos de criação, dois de confirmação e um de cancelamento. Na aba **Rede** do navegador, copie o `X-Correlation-ID` da resposta de uma confirmação. Procure esse valor nos logs (`docker compose logs --no-color backend | grep -F -- 'ID_COPIADO'`): a requisição, a publicação confirmada e o consumo devem compartilhar o ID. Execute `docker compose down` sem `-v` e `docker compose up -d --wait`. Entre de novo: a sessão reinicia com o processo, mas matrículas e eventos permanecem.
6. Saia e entre como `consulta`; repita a leitura da turma. As telas não devem oferecer formulários nem ações de escrita. Para o exercício seguinte, volte a entrar como `gestor`.

### Falha controlada do RabbitMQ

No ambiente local, pare apenas o broker e compare diagnóstico e prontidão:

```sh
api=http://localhost:8080
docker compose stop rabbitmq
curl -si "$api/actuator/health"
curl -si "$api/actuator/health/readiness"
```

O diagnóstico deve retornar `503` com `rabbit` indisponível e `db` saudável; a prontidão deve continuar em `200`. Cadastre um terceiro aluno fictício e inicie uma matrícula para ele. A API deve aceitá-la. Aguarde o primeiro reagendamento e procure a causa nos logs e na [outbox](#inspecionar-e-reprocessar-falhas); a métrica `matriculas.outbox.pendentes` deve subir e a auditoria ainda não deve conter o evento.

Religue com `docker compose start rabbitmq`. Confira a volta do diagnóstico para `200` e acompanhe a publicação e o consumo do mesmo `eventId`. A contagem de pendentes deve voltar ao valor anterior e a auditoria deve conter o evento uma única vez, sem reenviar a requisição. Os endpoints de métricas estão na seção de [observabilidade](#observabilidade-e-operação).

## Uso de IA

O GitHub Copilot CLI ajudou a decompor o enunciado em tarefas, implementar backend, frontend e Compose, ampliar os testes e organizar a documentação. A revisão humana registrada incluiu os diagnósticos do IntelliJ e do Mend, a configuração do ambiente Angular e os logs de inicialização do Flyway. O responsável pelo projeto escolheu manter a validação local e, no diferencial, complementar com build e testes em pull requests, sem deploy automático.

As sugestões sobre concorrência e mensageria foram verificadas com PostgreSQL e RabbitMQ reais, incluindo requisições sincronizadas, rollback, reentrega e recuperação após queda do broker. O build e os testes do Angular, junto com a navegação no Chrome pelo Compose, verificaram a interface. Os `@for` foram mantidos apesar do diagnóstico de iterador do IntelliJ: a checagem estrita e o build de produção não reproduziram o erro.

Os trechos mais críticos são a ordem **bloquear a turma → reler a matrícula → contar vagas**, a gravação da outbox na mesma transação e a confirmação da entrega somente após persistir a auditoria de forma idempotente. O [guia de arquitetura](docs/arquitetura.md) liga essas decisões ao código e aos testes.
