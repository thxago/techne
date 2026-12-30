# ADR 001 — Contextos Acadêmico e Auditoria no mesmo processo

**Estado:** aceita.

## Contexto

Cadastros, matrículas e vagas precisam de consistência transacional. Auditoria precisa registrar mudanças sem decidir regras de matrícula nem consultar dados pessoais dos cadastros.

## Alternativas

- Um módulo e esquema compartilhados: entrega inicial simples, mas qualquer serviço poderia ler ou escrever dados do outro contexto.
- Dois serviços com bancos independentes: isolamento de execução e dados, ao custo de mais deploys e configuração.
- Dois módulos e esquemas em um monólito modular, com contrato assíncrono.

## Decisão

Compor `academico` e `auditoria` em `app`. Cada módulo mantém seu Flyway e suas tabelas. Não há dependências Maven entre os módulos de negócio nem chaves estrangeiras entre esquemas. A auditoria recebe eventos técnicos versionados pelo RabbitMQ.

## Consequências

Há um único processo para iniciar e depurar. CPU, memória e instância PostgreSQL ainda são compartilhadas; um esquema separado não é uma barreira operacional. Se a carga ou a retenção da auditoria exigir independência, o contrato e a propriedade do histórico já permitem migrar o consumidor antes de separar o deploy.
