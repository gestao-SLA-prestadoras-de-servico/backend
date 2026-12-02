# Testes — [observabilidade - 07] Configurar alertas operacionais

**Data** 2026-12-01. **Branch** `feat/observability`.

## Validações automatizadas

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Sintaxe das regras | `promtool check rules` em `prom/prometheus:v3.16.0` | Arquivos válidos | `SUCCESS: 3 rules found` no arquivo padrão e `SUCCESS: 1 rules found` no opcional. | Passou |
| Transições | `promtool test rules alertas.test.yml` na mesma imagem | Estado pendente, disparo no limite e fim da janela de 30 s | `SUCCESS` nos cinco cenários. Inclui séries ausentes, DLQs independentes, vhost e sufixo da fila, MS ausente, todas as réplicas fora e uma réplica saudável. | Passou |
| Compose | `docker compose config --quiet` para dev, test e prod, com e sem o overlay | Seis combinações válidas | Código `0` nas seis, usando arquivos de ambiente da cópia. Em test e prod, a tentativa inicial só com `--env-file` explícito exigiu também os arquivos locais referenciados por `env_file`. | Passou após ajuste |
| Configuração carregada | `promtool check config /etc/prometheus/prometheus.yml` no container padrão | Um arquivo de regras com três alertas | `SUCCESS: 1 rule files found` e `SUCCESS: 3 rules found`. | Passou |
| Suíte do backend | `TZ=UTC ./mvnw clean test` | Execução pelo usuário, conforme o plano | Execução reservada ao usuário. | Não executado |

### Quebras controladas

Cada quebra foi feita em uma cópia descartável das regras. As quatro execuções de `promtool test rules` saíram com código `1` e `FAILED`.

| Quebra | Falha observada |
| --- | --- |
| Encurtar `for` de `AlvoIndisponivel` para 30 s e zerar `keep_firing_for` | Aos 1 min, retornou `firing` quando deveria estar `pending`. Aos 1 min 45 s, a instância que se recuperava já havia saído de `firing`. |
| Trocar `> 300` por `>= 300` | Aos 2 min, `OutboxAntiga` já estava `firing` quando deveria estar `pending`. |
| Remover o filtro de vhost da DLQ | A avaliação passou a retornar um alerta extra da fila no vhost `outro`. |
| Trocar a condição do MS para qualquer réplica com zero | O cenário de ausência retornou `nil` no lugar de `pending` aos 45 s. O cenário com uma réplica saudável retornou alerta quando deveria estar vazio. |

## Aceite em dev isolado

Projeto Compose `flowsla-obs07-tvgqyo`, com cópias em `/tmp`, credenciais descartáveis, portas de loopback, rede e volumes próprios. Os horários das avaliações abaixo estão em UTC. [Seção 3G do roteiro](../../plano-testes-manuais.md#3g-alertas-operacionais-observabilidade---07)

| Verificação | Como | Esperado | Obtido | Status |
| --- | --- | --- | --- | --- |
| Ambiente padrão | Iniciar backend, RabbitMQ, Prometheus e Grafana com o profile `ms` desligado | Backend e RabbitMQ saudáveis, três regras padrão | O backend registrou `Started BackendApplication`. O Flyway confirmou a versão 15 em `app_principal`. Backend e RabbitMQ com `up=1`, outbox com idade 0, MS sem série e três regras inativas na API e listadas no Grafana. | Passou |
| DLQ | Publicar pela DLX de notificações e retirar a mensagem pelo RabbitMQ Management | Um alerta por fila, disparo após 1 min e recuperação após 30 s | A instância de `notificacoes.interna.dlq`, vhost `/`, ficou pendente às 01:47:40 e disparou às 01:48:40. Com a profundidade de volta a zero, permaneceu em disparo às 01:48:55 e ficou inativa às 01:49:25. O Grafana exibiu **Pending** em uma repetição curta, além de **Firing** no disparo e na recuperação e **Normal** ao esvaziar. | Passou |
| Outbox | Inserir evento sintético com 6 min de idade e habilitar sua rota AMQP após o disparo | Disparo após 2 min de pendência acima de 300 s. Publicação pelo backend, idade 0 e recuperação | Pendente às 01:47:55, com idade observada de 386 s, e disparado às 01:49:55. Ao ligar a rota, o publicador preencheu `publicado_em` e a idade voltou a zero. O Grafana mostrou **Pending**, **Firing** durante o incidente e a recuperação e **Normal** após a API retornar inativo às 01:50:55. | Passou |
| Alvo obrigatório | Parar e restaurar o RabbitMQ da cópia | Queda por 1 min da instância, seguida da janela de recuperação | `rabbitmq:15692` ficou pendente às 01:51:10 e disparou às 01:52:10. O scrape voltou a `up=1`, e a regra ficou inativa às 01:53:25. O Grafana confirmou **Pending**, **Firing** durante o incidente e a recuperação e **Normal** ao fim da janela. | Passou |
| Recriação com o overlay | Recriar Prometheus e Grafana e comparar as montagens | Volumes preservados e quatro regras carregadas | Os dois volumes mantiveram seus nomes. A API e o Grafana listaram os dois grupos, e `promtool check config` encontrou dois arquivos com três regras padrão e uma opcional. | Passou |
| MS obrigatório | Aplicar overlay com o MS ausente e, após o disparo, subir o serviço com `--profile ms` | Alerta único por serviço, disparo após 1 min e recuperação ao coletar uma réplica saudável | Pendente às 01:54:01 e disparado às 01:55:01, com o rótulo `job=ms-notificacoes` e sem rótulo de instância. Às 01:55:54 a consulta já mostrava `up=1`, e às 01:56:31 a regra estava inativa. O Grafana confirmou **Pending**, **Firing** durante o incidente e a recuperação e **Normal** ao final. | Passou |
| Profile sem overlay | Remover o overlay, recriar só o Prometheus e manter o profile `ms` ativo | MS coletado e só as três regras padrão | `up{job="ms-notificacoes"}=1` e três regras na API e no Grafana. | Passou |
| Limpeza | Executar `down -v --rmi local` para a cópia e remover seu diretório | Recursos descartáveis removidos | Listagens vazias para os containers, volumes, rede e imagens locais do projeto. Diretório temporário removido. | Passou |

## Observações

- A primeira subida apresentou `Error when reading /var/lib/rabbitmq/.erlang.cookie: eacces`. A propriedade do cookie foi corrigida para `rabbitmq:rabbitmq` no volume descartável, com modo `400`.
- Nas tentativas iniciais, o Compose informou `dependency failed to start: container flowsla-obs07-tvgqyo-keycloak-1 is unhealthy` e, depois, `container flowsla-obs07-tvgqyo-grafana-1 is unhealthy`. O Keycloak ficou pronto após a importação do realm, e o Grafana respondeu após concluir migrações e instalar os plugins. O aceite prosseguiu com os mesmos volumes.
- A primeira captura do Grafana encontrou os grupos recolhidos. A repetição usou o modo **List** e conferiu os indicadores de estado de cada regra.
- Execução em test e prod ficou sem verificação. Nesses ambientes, a validação cobriu o modelo Compose. O cenário de múltiplas réplicas do MS foi coberto pelo `promtool`.
