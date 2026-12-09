# [plataforma - 08] Refatorar a suíte de testes

## Contexto e dependências

A suíte usa Java 21, Docker e Maven. O OpenAPI alimenta o frontend e os JSON Schemas fazem parte do contrato com o MS de notificações.

| Critério | Implementação |
| --- | --- |
| Compartilhar PostgreSQL por JVM e isolar os contextos | `PostgresTeste` inicia sob demanda e cria um banco por contexto Spring. Flyway e Hikari usam o mesmo banco. |
| Preservar testes de infraestrutura | MinIO e RabbitMQ continuam compartilhados, Keycloak e Mailpit são usados pelas integrações da Admin API e a execução JUnit continua em série. |
| Consolidar papéis e validações | `AcessoPorRotaTest` verifica as rotas exclusivas. `AutorizacaoTest` cobre o token e CORS. |
| Comparar contratos sem editar o checkout | `OpenApiContratoTest` e `SchemaNotificacaoTest` escrevem a saída em `target/contratos-gerados/`. As integrações verificam os payloads efetivamente persistidos. |
| Validar a combinação dos três repositórios no PR | O workflow integrado usa o token padrão de Actions para os checkouts públicos. A credencial de leitura de um GitHub App é usada quando `E2E_APP_ID` está configurada. |

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Ciclo de vida | Container do PostgreSQL no escopo da JVM | O fechamento ou descarte de um contexto Spring não interrompe os outros contextos. |
| Isolamento | Banco lógico, além do cache do Spring | Cada contexto executa Flyway em um namespace próprio, inclusive quando usa stubs ou configurações diferentes. |
| Fuso | Configuração de conexão existente do Hikari | As sessões da aplicação mantêm `America/Fortaleza` com a JVM em UTC. |

## Como verificar

Execute `TZ=UTC ./mvnw clean test`. Para atualizar os contratos após uma mudança intencional, use `make regenerar-contratos` e confira o diff. O workflow **Medição da suíte de testes** recebe o SHA original e compara as suítes no mesmo runner. Ele publica tempo, número de inicializações do PostgreSQL, estatísticas do cache Spring e cobertura JaCoCo, além de rodar a suíte atual em ordem inversa.
