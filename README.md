# Sistema acadêmico de matrículas

Fundação do sistema: backend modular em Java 21 e Spring Boot 4.2.1, e frontend Angular 22.3 com TypeScript. A aplicação inicia sem PostgreSQL ou RabbitMQ nesta etapa; a persistência, as regras acadêmicas e o consumo de eventos entram nas próximas tarefas.

## Executar e testar

Use JDK 21 (configure `JAVA_HOME`), Node.js 22.24.0 (`frontend/.nvmrc`) e npm 11.21.3 (`frontend/package.json`). O Maven Wrapper baixa o Maven 3.9.16; não é necessário instalar o Maven separadamente.

Em um terminal, na raiz do projeto:

```sh
cd backend
./mvnw verify
java -jar app/target/matriculas.jar
```

O teste do backend sobe a aplicação, verifica a composição dos contextos e consulta o endpoint de saúde. Com o JAR em execução, acesse <http://localhost:8080/actuator/health>.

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
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Conexão do PostgreSQL, a ser habilitada na persistência. Apenas a URL local tem valor no YAML. |
| `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME`, `SPRING_RABBITMQ_PASSWORD` | Conexão do RabbitMQ, a ser habilitada na mensageria. O YAML só define host e porta locais. |

Forneça as credenciais pelo ambiente de execução, sem gravá-las no repositório. Para alterar a porta do frontend em desenvolvimento, use `npm start -- --port 4300`.

## Fronteiras da arquitetura

Escolhi um **monólito modular** para ter um único processo Spring Boot para operar sem abrir mão de fronteiras verificáveis no build.

- `backend/academico`: dono dos cadastros, matrículas e vagas. `controller` e `dto` formam a borda HTTP; `application` coordena casos de uso e transações; `domain` contém as regras; `persistence` implementa o acesso a dados.
- `backend/auditoria`: dono do histórico que será alimentado por eventos. Não conhece serviços ou tabelas acadêmicas; o contexto acadêmico também não conhece serviços ou tabelas de auditoria.
- `backend/app`: ponto de entrada. Importa explicitamente a configuração Spring de cada contexto, sem implementar regras de negócio.

O Maven Enforcer proíbe dependências diretas e transitivas entre os dois módulos de negócio. Quando a mensageria for ligada, a comunicação entre contextos ocorrerá exclusivamente por eventos versionados no RabbitMQ; compartilhar um processo não autoriza chamadas ou acesso aos dados do outro contexto.