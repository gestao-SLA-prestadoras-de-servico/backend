# [carga - 01] Medir o fluxo de chamados e notificações com k6

**Requisitos e dependências.** RF-12, RF-16, RF-17, RF-49, RN-55 e RN-113/114. Requer os checkouts do backend e do `ms-notifications`, Python 3.10+, Docker local e Docker Compose com suporte a `!override` (2.24.4 ou superior).

## Contexto

O ensaio mede, em um mesmo host Linux, as operações da API que vão da abertura à atribuição e a drenagem dos eventos até os destinatários. A repetição estabelece uma referência para comparar versões na mesma máquina. A comparação entre uma e quatro réplicas permanece no [experimento de escala do MS](../../../../ms-notifications/docs/tasks/ms-not-16-escalabilidade.md).

## Critérios de aceite × solução

| Critério | Implementação |
| --- | --- |
| Stack descartável e pronta | Overlay sobre o Compose base, projeto e volumes inéditos a cada rodada, portas de gestão aleatórias em loopback, healthchecks e sondagens HTTP antes da preparação. |
| Quatro empresas com contratos, clientes e técnicos | Cadastros reais pela API e contratos vinculados à política `Padrão`. O gestor inicial do realm faz os cadastros e o Keycloak define as senhas das contas sintéticas. |
| Tokens reais fora da carga | Client confidencial `flowsla-k6` na cópia temporária do realm. Tokens novos antes de cada fase, com as audiências de ambos os serviços. |
| Smoke | Uma iteração com os retornos `201, 200, 200, 200`, exatamente um e-mail de posicionamento e uma notificação interna. |
| Baseline repetível | Aquecimento de 30 s a 1 chamado/s. Em seguida, patamares separados de 60 s a 1, 2 e 4 chamados/s. O comando executa duas rodadas com os mesmos parâmetros, cada uma com volumes novos. |
| Conferência de entregas | Operações aceitas definem as entregas esperadas. O Mailpit é conferido por assunto, número, título e destinatário. O MS é consultado com tokens de técnicos e gestor, por tipo e ID do chamado. A conferência cumulativa identifica duplicatas tardias em fases seguintes. |
| Drenagem e falhas | Até 120 s a contar da última resposta do fluxo. Erros HTTP, entregas ausentes, duplicadas ou incorretas, DLQs com mensagens e a falta de amostras de recursos sinalizam falha. Iterações descartadas sinalizam que a taxa planejada ficou por atingir. |
| Artefatos | Resumo do k6, IDs e status das operações, conferência com IDs de entrega, eventos e métricas de outbox, filas, CPU, memória, disco, SHAs, imagens e logs. Captura antes da remoção da stack. |
| Acompanhamento e cancelamento | O terminal mostra a etapa e a saída do Compose. Após 30 s de silêncio na etapa, mostra o tempo decorrido. Ctrl+C e SIGTERM encerram primeiro o comando ativo e só depois desmontam o projeto da rodada. O resultado registra o sinal e o estado da desmontagem. |

## Passos técnicos

1. Gerar ambiente, topologia do broker e realm descartáveis. Subir os serviços com o overlay de carga e sondar a prontidão.
2. Usar as APIs de cadastro e administração do Keycloak para preparar a massa. Distribuir chamadas entre as quatro empresas em rodízio.
3. Executar o k6 em container versionado. Usar a versão retornada pelo posicionamento na atribuição e registrar um ID de correlação por operação.
4. Amostrar recursos a cada 5 s. Depois de cada fase, consultar a outbox e as filas, paginar Mailpit e MS e confirmar a drenagem em leituras estáveis.
5. Gravar o resultado e os logs de cada rodada e remover os containers, a rede e os volumes daquele projeto.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Imagem | `grafana/k6:1.6.1` | Fixa a versão do gerador para comparações. |
| Executor | Taxa de chegada constante, com 8, 16 e 32 VUs pré-alocados | Mantém as chegadas independentes do tempo de resposta e evita alocar VUs durante a medição. |
| Autenticação | Grant de senha exclusivo do client temporário `flowsla-k6` | Exercita JWTs e papéis reais de contas sintéticas. |
| Preparação da massa e dos tokens | Até 15 s por chamada de preparação | A primeira execução do smoke com progresso expirou na preparação a frio. As sondagens de prontidão e as operações medidas pelo k6 mantêm os limites anteriores. |
| Drenagem | Gauges e filas durante a carga. Consulta direta e somente leitura à outbox depois da carga | A frequência de atualização do gauge da aplicação é de 15 s. A consulta direta lê o estado atual para a conferência. |
| Cancelamento | Comandos longos do Compose em um grupo de processos próprio e confirmação pelos rótulos do projeto | O Docker CLI e o plugin param antes da desmontagem. O daemon ainda pode concluir operações já aceitas, então o executor verifica os recursos restantes e repete a limpeza quando necessário. Sinais recebidos durante a desmontagem ficam registrados. |
| Correlação | ID de operação do ensaio, UUID do chamado e IDs de entrega. Eventos da outbox registrados em arquivo próprio | A API retorna a representação do chamado nas quatro operações. |
| P95 e vazão | P95 da duração HTTP de cada operação. A taxa efetiva usa iterações iniciadas divididas pelo tempo programado e também registra a taxa de conclusões | Separa atendimento da taxa pedida e conclusão de jornadas. Metas de latência ficam para depois da linha de base. |
| Escopo | API e MS com uma réplica cada, junto ao gerador | Cada rodada reproduz as mesmas condições de ensaio num único host. |

## Ao atualizar um ambiente existente

O executor cria seu próprio projeto Compose e usa credenciais efêmeras. Execute no host Linux dedicado ao ensaio e mantenha as condições de máquina e os parâmetros entre medições. As configurações da rodada incluem os containers já ativos para contextualizar o compartilhamento de recursos.

## Como verificar

- Use `make load-test-smoke` para o smoke ou `make load-test` para a linha de base. Cada alvo executa apenas o modo correspondente.
- [Roteiro de execução](../../plano-testes-manuais.md#9-ensaio-local-de-carga-com-k6).
- [Registro dos testes](../../testes/carga/carga-01-medir-fluxo-com-k6.md).
- [Guia de execução do k6](https://grafana.com/docs/k6/latest/get-started/running-k6/) · [Executor de taxa de chegada constante](https://grafana.com/docs/k6/latest/using-k6/scenarios/executors/constant-arrival-rate/) · [Métricas do k6](https://grafana.com/docs/k6/latest/using-k6/metrics/reference/).
