# ADR 002 — Serializar mudanças de vagas por turma

**Estado:** aceita.

## Contexto

Duas transações podem ler a mesma vaga livre. A unicidade `(aluno_id, turma_id)` impede um vínculo duplicado, mas não impede dois alunos diferentes de confirmar a última vaga.

## Alternativas

- Contar confirmadas sem trava: requisições concorrentes podem exceder a capacidade.
- Usar isolamento serializável e repetir transações abortadas: protege o invariante, mas exige retries de toda a operação.
- Manter um contador com atualização condicional: pode evitar a contagem, mas cria outro estado para sincronizar e reconciliar.
- Bloquear a linha da turma e contar o estado real em `READ COMMITTED`.

## Decisão

Bloquear a turma antes de carregar a matrícula e contar confirmadas. Criação, confirmação, cancelamento e mudanças da turma que afetam o invariante respeitam a mesma trava. A alteração da matrícula e o registro da outbox fazem parte do mesmo commit.

## Consequências

Turmas diferentes progridem em paralelo, mas uma turma com alta demanda acumula espera. Quem perde a disputa recebe `409 SEM_VAGAS`; reenvios para uma matrícula já confirmada não geram outro evento. O teste concorrente usa o PostgreSQL para demonstrar a espera e verifica o estado após o commit.
