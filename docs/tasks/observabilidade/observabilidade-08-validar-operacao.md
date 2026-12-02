# [observabilidade - 08] Validar e documentar a operação completa

**Requisitos e dependências.** RF-63, RF-64 e RF-65. Consolida o scrape, a mensageria, a coleta do MS, o dashboard e os alertas das etapas 01 a 07.

## Contexto

As etapas anteriores verificaram os componentes individualmente, principalmente em dev. Esta etapa reúne os procedimentos de operação e confere como a stack se comporta em dev e test. A verificação de produção limita-se ao modelo Compose e a consultas de leitura quando houver uma stack acessível.

## Critérios de aceite × solução

| Critério | Solução |
| --- | --- |
| Stack e alvos por ambiente | Matriz de configuração e coleta para dev, test e prod. Em dev e test, consultar saúde, alvos, dashboard e regras. |
| Cenários manuais | Acompanhar uma pendência da outbox até a publicação, a profundidade da fila, o encaminhamento à DLQ e a marcação de SLA pela aplicação. |
| Roteiro acessível | Seção 3H com ações, resultados esperados e caminhos pelo Bash e pela interface. O Swagger UI cobre o fluxo de negócio e as interfaces de operação mostram os sinais coletados. |
| Referência técnica | Convenções de observabilidade com decisões, motivos, arquivos e um bloco exclusivo do `ms-notificacoes`. |
| Evidências e lacunas | Registro dos comandos, ambientes, resultados e cenários que ficaram sem execução. |

## Passos técnicos

1. Conferir os arquivos Compose e os serviços existentes antes de executar verificações.
2. Validar dev e test e registrar a diferença entre o MS opcional ausente e a coleta após conectar o serviço.
3. Executar os cenários com massa identificada, observar a mudança no banco ou RabbitMQ e conferir a série no Prometheus.
4. Consolidar as orientações no roteiro manual e na referência do módulo.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Produção | Configuração estática e consultas de leitura somente se a stack já estiver acessível | A validação preserva o estado da implantação e registra separadamente a execução observada. |
| Dev e test | Usar os ambientes de desenvolvimento e testes sem cópia do repositório. Quando precisarem coexistir, usar projetos Compose, portas e redes distintos | O roteiro é aplicável aos ambientes já mantidos pela equipe. O projeto e as portas distintos permitem validar o overlay de test sem interromper dev. |
| Interfaces | Usar Swagger UI para operações de negócio, RabbitMQ Management para filas e Grafana ou Prometheus para observação | A etapa reaproveita as interfaces existentes. O SQL prepara casos determinísticos, como um relógio já vencido. |
| Registros | Manter a referência do módulo no backend com um bloco dedicado ao serviço irmão | A equipe consegue consultar a operação integrada e a responsabilidade de cada repositório a partir do mesmo documento. |

## Atenção ao atualizar um ambiente existente

Confira as portas, a rede e o nome do projeto antes de subir um ambiente. Em um ambiente criado antes da autenticação do scrape, valide o client `flowsla-metrics` no realm existente. Habilite o Swagger em test somente para a validação local, com o endereço de callback registrado no Keycloak. Use nomes de massa exclusivos e confira o projeto Compose antes de executar operações que mudam estado.

## Como verificar

- [Seção 3H do roteiro](../../plano-testes-manuais.md#3h-validação-da-operação-completa-observabilidade---08).
- [Convenções de observabilidade](CONVENÇÕES_OBSERVABILIDADE.md).
- [Registro dos testes](../../testes/observabilidade/observabilidade-08-validar-operacao.md).
