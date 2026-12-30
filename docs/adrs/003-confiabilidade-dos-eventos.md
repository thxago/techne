# ADR 003 — Outbox transacional, entrega pelo menos uma vez

**Estado:** aceita.

## Contexto

Uma matrícula confirmada e seu evento não podem divergir porque o broker estava fora do ar. O consumidor pode falhar depois de persistir, antes de confirmar a entrega.

## Alternativas

- Publicar antes ou depois do commit, sem persistir a intenção: pode publicar um rollback ou perder o evento na janela entre sistemas.
- Usar CDC sobre a outbox: reduz polling, mas acrescenta um conector e sua operação.
- Manter outbox com despachante local, confirmações do broker e consumidor idempotente.

## Decisão

Gravar o envelope v1 na transação da matrícula. Despachar com `SKIP LOCKED`, publicação obrigatória e ACK correlacionado; manter a linha para retry se houver falha ou falta de rota. Na auditoria, usar `event_id` único e confirmar a entrega após o commit. Envelopes inválidos ou falhas esgotadas vão para a DLQ.

## Consequências

A API permanece pronta se apenas o broker cair; a auditoria pode atrasar ou receber mensagens fora de ordem. Há duplicidade possível entre ACK e commit ou entre commit e ACK de consumo, não promessa de *exactly once*. A deduplicação só funciona quando o reenvio mantém `eventId`. Operação precisa acompanhar idade das pendências, falhas e DLQ.
