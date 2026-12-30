# Arquitetura do sistema de matrículas

A solução é um **monólito modular**: um processo Spring Boot atende a API e hospeda o consumidor de auditoria. Isso reduz a infraestrutura operacional sem misturar as regras, as tabelas ou as migrations dos dois contextos. Para reproduzir o fluxo, use o [roteiro no README](../README.md#roteiro-de-validação-ponta-a-ponta).

```mermaid
flowchart LR
    browser["Navegador"] --> frontend["Nginx / Angular"]
    frontend -->|"/api/v1"| api

    subgraph app["Processo Spring Boot (app)"]
        api["Acadêmico: API e transações"]
        relay["Acadêmico: despachante da outbox"]
        consumer["Auditoria: consumidor"]
    end

    subgraph postgres["PostgreSQL: banco matriculas"]
        academic[("academico: cadastros, matrículas e outbox")]
        audit[("auditoria: histórico")]
    end

    subgraph rabbit["RabbitMQ"]
        topic["Exchange matriculas.eventos"]
        queue["Fila auditoria.matriculas.v1"]
        dlq["Fila auditoria.matriculas.dlq"]
    end

    api -->|"matrícula + outbox no mesmo commit"| academic
    relay <-->|"seleciona e marca envio"| academic
    relay -->|"publica evento v1"| topic
    topic --> queue
    queue --> consumer
    consumer -->|"insere por event_id"| audit
    queue -->|"rejeição via auditoria.falhas"| dlq
```

- **Acadêmico:** a borda HTTP (`controller` e `dto`) delega aos casos de uso em `application`. `domain` decide as transições e `persistence` implementa consultas e bloqueios. O mapeamento XML mantém o domínio independente de JPA. O contexto é dono dos cadastros, das matrículas e da outbox.
- **Auditoria:** recebe o contrato v1 pelo RabbitMQ e é dona do histórico. Não consulta cadastros ou serviços do Acadêmico. O [DDL de auditoria](../backend/auditoria/src/main/resources/db/migration/auditoria/V1__criar_historico_matriculas.sql) não cria chaves estrangeiras para o outro contexto.
- **Composição:** [`MatriculasApplication`](../backend/app/src/main/java/br/com/matriculas/app/MatriculasApplication.java) importa as duas configurações; [`MigracoesConfiguration`](../backend/app/src/main/java/br/com/matriculas/app/MigracoesConfiguration.java) aplica as migrations de cada esquema, com históricos separados. O Enforcer nos POMs de [Acadêmico](../backend/academico/pom.xml) e [Auditoria](../backend/auditoria/pom.xml) impede dependências diretas e transitivas entre eles. Hoje compartilham a JVM e a conexão ao mesmo banco, não um modelo de dados.

O módulo `app` também protege a borda HTTP com [Spring Security](../backend/app/src/main/java/br/com/matriculas/app/seguranca/SegurancaConfiguration.java): `GESTOR` pode escrever, `CONSULTA` só lê. A sessão fica no servidor, e as escritas exigem token CSRF. Isso não muda o contrato dos eventos nem introduz identidade de usuário no histórico.

**Registros de decisão:** [fronteiras de contexto](adrs/001-fronteiras-de-contexto.md), [controle de vagas](adrs/002-controle-de-vagas.md) e [confiabilidade dos eventos](adrs/003-confiabilidade-dos-eventos.md).

## Confirmação e disputa pela última vaga

1. [`MatriculaController`](../backend/academico/src/main/java/br/com/matriculas/academico/controller/MatriculaController.java) recebe `POST /api/v1/matriculas/{id}/confirmacao`. [`MatriculaService.confirmar`](../backend/academico/src/main/java/br/com/matriculas/academico/application/MatriculaService.java) abre uma transação `READ COMMITTED` e consulta apenas o ID da turma da matrícula.
2. [`TurmaRepository.findByIdForUpdate`](../backend/academico/src/main/java/br/com/matriculas/academico/persistence/TurmaRepository.java) adquire o bloqueio pessimista de escrita na linha da turma. Só então o serviço carrega a matrícula e usa [`MatriculaRepository.countConfirmadasPorTurma`](../backend/academico/src/main/java/br/com/matriculas/academico/persistence/MatriculaRepository.java) para contar as vagas ocupadas. Carregar a entidade antes do bloqueio poderia deixar seu estado antigo no contexto de persistência.
3. [`Matricula.confirmar`](../backend/academico/src/main/java/br/com/matriculas/academico/domain/Matricula.java) verifica o estado, a abertura da turma e a capacidade. O retorno distingue transição de repetição; só uma mudança efetiva registra evento. O trecho abaixo roda **com o bloqueio já adquirido**:

   ```java
   long ocupadas = matriculas.countConfirmadasPorTurma(matricula.getTurma().getId());
   if (matricula.confirmar(ocupadas)) {
       outbox.registrar(CONFIRMADA, matricula);
   }
   ```

4. O commit grava a mudança e a outbox, e libera a trava. Se duas matrículas pendentes disputarem a última vaga, a segunda releitura encontra a vaga ocupada: a resposta é `409 SEM_VAGAS`, sem mudança nem evento de confirmação. Se as duas requisições forem para a mesma matrícula, a releitura encontra `CONFIRMADA` e retorna `200` sem novo evento.

O cancelamento também usa o bloqueio da turma. Como só `CONFIRMADA` ocupa vaga, cancelar uma confirmada reduz a próxima contagem, e cancelar uma pendente não a altera. [`TurmaService.editar`](../backend/academico/src/main/java/br/com/matriculas/academico/application/TurmaService.java) usa o mesmo bloqueio para não reduzir a capacidade abaixo das confirmações. A [restrição `UNIQUE (aluno_id, turma_id)`](../backend/academico/src/main/resources/db/migration/academico/V1__criar_modelo_academico.sql) protege a duplicidade do par mesmo após cancelamento; ela não é a proteção da capacidade.

## Do commit à auditoria

1. [`RegistroOutbox.registrar`](../backend/academico/src/main/java/br/com/matriculas/academico/eventos/RegistroOutbox.java) exige uma transação já aberta. Grava um envelope v1 com `eventId` e `correlationId` em `academico.outbox_matriculas`. Um rollback desfaz a matrícula e seu evento juntos. A requisição não publica diretamente no RabbitMQ.
2. [`OutboxAgendamento`](../backend/academico/src/main/java/br/com/matriculas/academico/eventos/OutboxAgendamento.java) chama [`DespachanteOutbox.despacharProximo`](../backend/academico/src/main/java/br/com/matriculas/academico/eventos/DespachanteOutbox.java) fora da transação de negócio. Em uma nova transação, [`OutboxRepository.bloquearProximo`](../backend/academico/src/main/java/br/com/matriculas/academico/persistence/OutboxRepository.java) usa `FOR UPDATE SKIP LOCKED`. O envio persistente leva o `eventId` como `message_id`; só se marca `enviado_em` com ACK correlacionado e sem `basic.return`.
3. [`TopologiaAuditoria`](../backend/auditoria/src/main/java/br/com/matriculas/auditoria/mensageria/TopologiaAuditoria.java) liga a fila de auditoria às chaves v1 de criação, confirmação e cancelamento. [`ConsumidorMatriculas`](../backend/auditoria/src/main/java/br/com/matriculas/auditoria/mensageria/ConsumidorMatriculas.java) valida o envelope e chama [`HistoricoMatriculas.registrar`](../backend/auditoria/src/main/java/br/com/matriculas/auditoria/mensageria/HistoricoMatriculas.java), que grava em uma transação com `ON CONFLICT (event_id) DO NOTHING`. O listener só conclui com sucesso após o commit, antes de o contêiner AMQP confirmar a entrega.

**Falha de publicação.** NACK, falta de rota, expiração ou falha de envio deixam o evento na outbox para nova tentativa com atraso crescente, limitado a 60 segundos. A API permanece pronta se só o broker falhar. Confira a fila de pendências, o motivo nos logs e a saúde do RabbitMQ. Depois de corrigir a causa, aguarde o retry ou reagende o mesmo `eventId` pelo [procedimento do README](../README.md#inspecionar-e-reprocessar-falhas).

**Falha de consumo.** Para erros transitórios de persistência, há até três tentativas. Envelope inválido ou falha esgotada segue para a DLQ. Combine `x-death`, `eventId` e a métrica `matriculas.mensageria.falhas` filtrada por `etapa:consumo` para separar problema de contrato de falha de persistência. Corrigida a causa de um evento válido, republique com a identidade original e só confirme a entrega da DLQ depois de verificar o histórico. Os [comandos de diagnóstico e reprocessamento](../README.md#inspecionar-e-reprocessar-falhas) usam a topologia entregue.

[`FiltroCorrelacao`](../backend/app/src/main/java/br/com/matriculas/app/observabilidade/FiltroCorrelacao.java) liga HTTP, outbox e consumo pelo `correlationId`. `eventId` identifica um único evento ao longo de suas tentativas. A [operação no README](../README.md#observabilidade-e-operação) descreve os logs JSON, as métricas e a diferença entre liveness, readiness e diagnóstico.

No [modo de tracing](../README.md#tracing-com-opentelemetry), o [contexto W3C](../backend/academico/src/main/java/br/com/matriculas/academico/eventos/RastreamentoOutbox.java) da requisição é salvo como `traceparent` na outbox, junto com a mudança. Cada tentativa cria um span de publicação e propaga o contexto dele apenas no cabeçalho AMQP; o consumidor cria um span filho. O envelope v1 não muda. Sem contexto anterior (por exemplo, linhas anteriores à migration), a publicação inicia um novo trace quando o tracing está ligado.

## Trade-offs e evolução

| Decisão atual | Benefício e limite |
| --- | --- |
| Serializar apenas a turma em disputa | Turmas diferentes podem progredir em paralelo. Uma turma popular tem fila de espera no banco; qualquer novo caminho de escrita precisa respeitar a mesma trava. A restrição de unicidade não substitui esse protocolo. |
| Gravar a outbox junto da matrícula | A operação não espera pelo broker. O histórico é eventualmente consistente; queda prolongada acumula pendências. É possível publicar mais de uma vez se houver falha entre o ACK e o commit da outbox, ou receber novamente após um commit sem ACK de consumo. O histórico deduplica por ID e aceita eventos fora de ordem; não é fonte do estado atual da matrícula. |
| Compartilhar JVM e instância PostgreSQL | Menos processos para operar, mas Acadêmico e Auditoria ainda compartilham recursos e falhas de infraestrutura. Separar schemas protege a propriedade lógica dos dados, não cria isolamento operacional ou de instituições. |
| Paginar por deslocamento com ID crescente | Resposta limitada e ordem estável na mesma lista, sem contar o total. Inserções ou mudanças de estado entre chamadas podem deslocar itens; para listas grandes ou muito voláteis, avaliar paginação por cursor. |

**Próximos passos, não implementados:**

- **Escala de um campus.** Primeiro, medir latência e espera pelo bloqueio na confirmação e a idade do evento pendente mais antigo. Definir alertas, retenção da outbox já publicada e da DLQ, e política de reprocessamento. Só mudar a estratégia de vagas se a contenção justificar; manter o teste de última vaga como invariante.
- **Múltiplas instituições.** Hoje os papéis são globais e a sessão é local ao processo; não há isolamento por instituição. Antes de atender múltiplos clientes, identificar a instituição pelo contexto autenticado e impor o escopo em consultas, vínculos, restrições e contratos de evento. Medir volume e exigências de isolamento para decidir entre banco compartilhado com chaves e índices por instituição ou instâncias separadas.
- **Extrair auditoria.** Fazer isso quando a carga, retenção ou exigência de disponibilidade exigir deploy e banco independentes. Criar uma fila separada para o novo consumidor, validar o histórico em paralelo com os mesmos `eventId`s e planejar backfill e corte. A comparação e a possibilidade de voltar à fila anterior vêm antes de desligar o consumidor do monólito.
- **Migrar legado.** A [estratégia de migração incremental](migracao-legado.md) define adaptador, mapeamento, validação por turma, corte com um único dono de escrita e rollback. Nenhum legado está integrado.

## Fixação

1. Execute a [demonstração](../README.md#roteiro-de-validação-ponta-a-ponta): crie duas pendentes em uma turma de capacidade 1, confirme a primeira, mostre o conflito da segunda, cancele e confirme a segunda. Abra a consulta por aluno, por turma e a auditoria.
2. Explique por que ler apenas o ID antes de bloquear importa. Em [`MatriculasApiTest.duasConfirmacoesDisputamAUltimaVaga`](../backend/app/src/test/java/br/com/matriculas/app/MatriculasApiTest.java), uma transação de teste segura a linha até o PostgreSQL mostrar duas requisições HTTP independentes aguardando. Depois de liberar, o teste verifica `200`/`409`, estados e uma única confirmação no banco. `duasConfirmacoesDaMesmaMatriculaSoPersistemUmEventoDeConfirmacao` verifica os dois `200` e apenas um evento de confirmação na outbox.
3. Siga uma confirmação pelo `correlationId`. Para mostrar o diagnóstico de consumo sem adulterar dados do ambiente, use [`MensageriaMatriculasTest.mensagemInvalidaVaiUmaVezParaDlq`](../backend/app/src/test/java/br/com/matriculas/app/MensageriaMatriculasTest.java): o teste usa o RabbitMQ real, confirma a rejeição em `x-death`, confere métrica e log e verifica que não há linha na auditoria. O teste `retryDeCommitEReprocessamentoDaDlqPreservamOEvento` demonstra a recuperação mantendo a identidade.
4. Justifique o custo do bloqueio e da auditoria assíncrona. Com mais tempo, priorize medir contenção e idade da outbox antes de distribuir o sistema. Explique o [uso de IA e como as sugestões foram verificadas](../README.md#uso-de-ia).
