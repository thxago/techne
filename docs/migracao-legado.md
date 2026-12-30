# Estratégia de migração incremental de um legado acadêmico

**Proposta, não implementada.** Não há legado integrado neste projeto. O plano pressupõe acesso autorizado a uma exportação consistente de cadastros e matrículas e, para migrar sem pausa longa, a mudanças ordenadas desde o ponto da exportação. Sem isso, a alternativa é uma janela de escrita suspensa para extrair e reconciliar.

## Fronteira de adaptação

Uma fachada recebe as operações de consulta e matrícula e encaminha cada turma para o sistema que detém sua escrita. Um adaptador do legado traduz IDs, códigos e estados para o contrato acadêmico, sem propagar o esquema antigo para controladores, domain ou auditoria. O mapeamento é persistente e único por `(origem, tipo, id_externo)` e carregado na ordem curso, disciplina, turma, aluno e matrícula. Verifique antes do corte que cancelamento, turma fechada e repetição da confirmação têm a mesma semântica. Não deduza um estado desconhecido nem converta um cancelamento em exclusão.

Durante o corte parcial, a consulta por aluno reúne matrículas de turmas que podem ter donos diferentes. Leia cada turma no lado que atende suas escritas, converta para os IDs canônicos e aplique o filtro e a ordem global antes de paginar. Valide também um aluno com matrículas nos dois lados: a transição de página não pode omitir nem duplicar vínculos em uma lista estável.

## Etapas e critérios de avanço

| Etapa | Execução | Avance somente quando |
| --- | --- | --- |
| Inventário | Classificar estados; identificar órfãos, pares repetidos e turmas com mais confirmadas que a capacidade. Definir o tratamento de históricos que não cabem no modelo alvo. | Cada estado tem uma regra explícita e cada exceção foi resolvida ou excluída do piloto com justificativa. |
| Cópia inicial | Registrar um marcador consistente da origem, importar a cópia e aplicar as mudanças posteriores em ordem por turma. Tornar a importação repetível pela chave externa e pela versão na origem. Encaminhar histórico importado por uma trilha separada, sem simular novas confirmações. | Reexecutar o lote não altera os totais. O relatório por turma confere chaves, vínculos, contagens por estado e capacidade, e não retorna diferenças não explicadas. |
| Leitura em paralelo | Atender pelo legado enquanto a fachada compara a leitura do destino para o mesmo marcador, sem autorizar escrita no destino. | Consultas por aluno e turma retornam os mesmos vínculos, estados e ordenação normalizada no piloto; o atraso da replicação fica abaixo do limite acordado. |
| Corte do piloto | Bloquear novas escritas do legado nas turmas piloto, drenar as requisições e aplicar até o último marcador. Reconciliar novamente e só então mudar o roteamento de escrita para o Acadêmico. | Nenhuma diferença pendente. Passam confirmação concorrente da última vaga, cancelamento, duplicidade e reprocessamento sem perda ou repetição no histórico. |
| Ampliação | Monitorar conflitos, pendências de replicação e consistência do histórico; migrar o próximo lote de turmas somente após a janela de observação acordada. | Nenhuma violação de capacidade ou unicidade e nenhum evento sem destino ou reconciliação. |

## Retorno ao legado

Antes de liberar escrita no destino, basta reverter o roteamento e liberar a origem. Após o corte, congele primeiro as escritas do destino e preserve backups, marcadores e o diário das mudanças. Reaplique, pela fronteira de adaptação, as operações que o legado consegue representar, na ordem original e de forma idempotente. Compare o conjunto de matrículas, estados e ocupação em cada turma antes de liberar a escrita no legado. Não há escrita dupla simultânea; uma divergência ou estado sem representação mantém a turma bloqueada para intervenção, em vez de perder mudanças silenciosamente.

Ensaie o corte e o retorno com uma turma aberta lotada, uma fechada, uma cancelada, uma chave repetida e um vínculo órfão. Registre apenas IDs técnicos e totais nos relatórios operacionais. A [arquitetura entregue](arquitetura.md#confirmação-e-disputa-pela-última-vaga) é a referência para validar os invariantes no destino.
