# Sistema acadêmico de matrículas

Sistema modular em Java 21 e Spring Boot 4.2.1, com API REST de cadastros e matrículas, frontend Angular 22.3, persistência no PostgreSQL e auditoria assíncrona via RabbitMQ.

## Executar e testar

Use JDK 21 (configure `JAVA_HOME`), Node.js 22.24.0 (`frontend/.nvmrc`) e npm 11.21.3 (`frontend/package.json`). O Maven Wrapper baixa o Maven 3.9.16; não é necessário instalar o Maven separadamente.

Na raiz do projeto, com o Docker em execução:

```sh
cd backend
./mvnw verify
```

Os testes de integração iniciam PostgreSQL 17.12 e RabbitMQ 4.3.8 isolados via Testcontainers, sem depender de serviços ou credenciais locais. Exercitam cadastros, matrículas, concorrência por vagas, Swagger, saúde e mensageria, incluindo rollback, queda do broker, duplicidade, retries e reprocessamento da DLQ.

Para executar o JAR, use um PostgreSQL e um RabbitMQ existentes ou inicie os dois para desenvolvimento. Exemplo em Bash, dentro de `backend/`:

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

Confirme que os serviços aceitam conexões e inicie a aplicação:

```sh
docker exec matriculas-postgres pg_isready -h 127.0.0.1 -d matriculas
docker exec matriculas-rabbitmq rabbitmq-diagnostics -q check_port_connectivity
java -jar app/target/matriculas.jar
```

Com o JAR em execução, acesse <http://localhost:8080/actuator/health>. O painel local do RabbitMQ fica em <http://localhost:15672>. Para encerrar os serviços de desenvolvimento, use `docker stop matriculas-rabbitmq matriculas-postgres`; os volumes conservam os dados.

Em outro terminal, na raiz:

```sh
cd frontend
npm ci
npm run build
npm test
npm run format:check
npm start
```

O build gera `frontend/dist/frontend/browser/`. Os testes são não interativos e cobrem navegação, validação de formulários, estados de matrícula e conflitos da API. Com o backend na porta `8080`, acesse <http://localhost:4200>: o Angular encaminha `/api/v1` para o backend pelo `frontend/proxy.conf.json`.

## Configuração por ambiente

O backend usa o binding nativo do Spring Boot para sobrescrever `backend/app/src/main/resources/application.yml`.

| Variáveis | Uso |
| --- | --- |
| `SERVER_PORT` | Porta HTTP do backend, padrão `8080`. |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Conexão do PostgreSQL. A URL padrão é `jdbc:postgresql://localhost:5432/matriculas`; forneça usuário e senha no ambiente. |
| `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME`, `SPRING_RABBITMQ_PASSWORD` | Conexão do RabbitMQ, por padrão em `localhost:5672`. Forneça usuário e senha no ambiente. |

Forneça as credenciais pelo ambiente de execução, sem gravá-las no repositório. Para alterar a porta do frontend em desenvolvimento, use `npm start -- --port 4300`.

## Interface acadêmica

Use o menu **Alunos**, **Cursos**, **Disciplinas** e **Turmas** para cadastrar e consultar registros. Para criar uma disciplina, selecione um curso já cadastrado. Para criar uma turma, selecione uma disciplina e informe a capacidade e o estado. A lista permite editar e excluir; exclusões pedem confirmação e a API informa se ainda há registros vinculados.

Em **Matrículas**, escolha um aluno e uma turma e clique em **Criar matrícula**. A tela exibe a matrícula pendente e as ações disponíveis. Use **Consultar matrículas** para listar por aluno ou turma. Se a confirmação falhar por lotação, turma fechada ou mudança concorrente, a interface mostra o conflito e relê a consulta aplicável. O estado mostrado vem da API: a interface não reserva vagas nem confirma antes da resposta.

O frontend usa o mesmo endereço relativo `/api/v1` em desenvolvimento e em produção. O `frontend/nginx.conf` serve o build, mantém as rotas diretas do Angular e encaminha `/api/v1` para o serviço `backend:8080` na rede do Compose.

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

O módulo `academico` é dono do esquema e das migrations em `db/migration/academico`. O módulo `auditoria` mantém suas migrations em `db/migration/auditoria`. O Flyway cria os dois esquemas e mantém um histórico de migração em cada um; a conexão precisa de permissão para criá-los na primeira inicialização. Não há chaves estrangeiras entre contextos. O Hibernate apenas valida o esquema acadêmico. O mapeamento XML mantém as classes de domínio independentes de JPA.

O PostgreSQL impede a exclusão de registros referenciados e rejeita um segundo vínculo para o mesmo aluno e turma, inclusive após cancelamento. A restrição única indexa as consultas por aluno; o índice `(turma_id, status)` cobre buscas por turma e a contagem de `CONFIRMADA`.

As escritas de matrícula e as alterações da turma usam `TurmaRepository.findByIdForUpdate` na mesma linha de turma, em transações `READ COMMITTED`. Para confirmar ou cancelar, o serviço consulta apenas o ID da turma antes de bloqueá-la e só depois carrega a matrícula. Assim, quem espera o bloqueio enxerga o estado confirmado pela transação anterior antes de decidir. Vagas ocupadas são contadas no banco, sem contador separado. Somente a criação e mudanças efetivas de estado registram eventos na mesma transação da matrícula.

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

O evento usa IDs técnicos, sem nomes ou e-mails. `eventId` também é o `message_id` AMQP. A mensagem propaga o `correlationId` válido do contexto de logging, ou usa o próprio `eventId` na ausência dele. Os logs das fronteiras de publicação e consumo registram esses IDs, sem imprimir o corpo. Para exibir os campos ao investigar no console, inicie o JAR com `LOGGING_STRUCTURED_FORMAT_CONSOLE=logstash`.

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

**Consumo.** O consumidor faz até três tentativas para falhas transitórias, com esperas de 200 e 400 ms. Mensagens inválidas ou com tentativas esgotadas são rejeitadas sem requeue e seguem pela exchange `auditoria.falhas`, chave `matricula.falha.v1`, para `auditoria.matriculas.dlq`. No painel, inspecione a DLQ com requeue habilitado para não remover a mensagem. Confira o `x-death` (origem, rota e motivo). Isole mensagens fora do contrato v1 em vez de reenviá-las.

Para reprocessar um evento válido após corrigir a causa, use um cliente AMQP:

1. Leia da DLQ com `basic.get` e confirmação manual (`autoAck=false`). Mantenha a entrega original pendente.
2. Republique na exchange de eventos com a chave original da tabela, o corpo original, `message_id` e `correlation_id` originais, `content_type=application/json`, `delivery_mode=2` e `mandatory=true`. Aguarde o ACK do broker e verifique que não houve `basic.return`.
3. Consulte `SELECT * FROM auditoria.eventos_matricula WHERE event_id = '3ed94355-ffc5-42ed-9273-906b15007710';` com o ID real e confira os dados do evento. Só após verificar o histórico confirme a entrega original da DLQ com `basic.ack`. Se não conseguir verificar, devolva a entrega original à DLQ com `basic.nack` e `requeue=true` e investigue antes de repetir.

O teste `MensageriaMatriculasTest` reproduz ambos os reprocessamentos com PostgreSQL e RabbitMQ reais.

## Fronteiras da arquitetura

Escolhi um **monólito modular** para ter um único processo Spring Boot para operar sem abrir mão de fronteiras verificáveis no build.

- `backend/academico`: dono dos cadastros, matrículas e vagas. `controller` e `dto` formam a borda HTTP; `application` coordena casos de uso e transações; `domain` contém as regras; `persistence` implementa o acesso a dados.
- `backend/auditoria`: dono do histórico alimentado por eventos. Não conhece serviços ou tabelas acadêmicas; o contexto acadêmico também não conhece serviços ou tabelas de auditoria.
- `backend/app`: ponto de entrada. Importa explicitamente a configuração Spring de cada contexto, sem implementar regras de negócio.

O Maven Enforcer proíbe dependências diretas e transitivas entre os dois módulos de negócio. A comunicação entre contextos ocorre exclusivamente por eventos versionados no RabbitMQ; compartilhar um processo não autoriza chamadas ou acesso aos dados do outro contexto.