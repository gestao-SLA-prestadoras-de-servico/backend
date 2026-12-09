# [relatorio - 03] Painel do gestor

> Requisito: RF-38 (apoio à gestão) · Depende de: [relatorio - 01], [chamado - 13]

## Contexto

A tela "Painel" do gestor baixava a fila inteira de chamados para contar no navegador e mostrava um cumprimento de SLA fictício. Esta task entrega um endpoint agregado, calculado no banco, com a fila por estado, as violações em andamento, a carga por técnico e o cumprimento dos últimos 30 dias.

## Critérios de aceite × solução

| Critério | Solução |
| --- | --- |
| `GET /api/painel` restrito a GESTOR, sem parâmetros | `PainelController` com `@PreAuthorize("hasRole('GESTOR')")` e a rota `/api/painel` no bean `RegrasAcesso` do módulo `relatorio`. |
| `porEstado` traz sempre os 4 estados não finais, em ordem, com zero quando vazio | `PainelRepository` agrupa por estado em SQL; o serviço percorre `EstadoChamado` sem os finais (`finalizado()`) e preenche zero. |
| `aguardandoTriagem` é igual a `porEstado[ABERTO]` | Sai da mesma contagem. |
| `violacoes` só conta chamados não finais com relógio ativo violado | `relogio_sla` junto de `chamado`, com `ativo` e `violado_em is not null` e estado não final; `chamados` usa `count(distinct chamado_id)` e `porRelogio` traz sempre os 3 tipos. |
| `cargaPorTecnico` com os mesmos números de `GET /api/tecnicos` | Técnicos ativos vêm da nova porta `identidade.api.TecnicosAtivosConsulta`; a contagem usa a mesma porta de `GET /api/tecnicos` (`ChamadosDoTecnico.contarNaoFinalizados`). |
| `cumprimento30Dias` bate com o relatório do mesmo intervalo | Chama `RelatorioSlaService.gerar(agora − 30 dias, agora, null, null)` e usa `geral()`; `agora` vem do `Clock` injetado. |
| `atividade`: chamados recebidos e resolvidos por dia nos últimos 7 dias, para o gráfico do painel | `PainelService` monta os 7 dias até hoje no fuso do `Clock` (`app.fuso-horario`), com zero nos dias sem movimento; `PainelRepository` conta `aberto_em` em `chamado` e as mudanças de estado para RESOLVIDO em `chamado_historico`, agrupando pelo dia local. |
| Contagens por SQL agregado, sem carregar entidades | `PainelRepository` com `NamedParameterJdbcTemplate`, como `RelatorioSlaRepository`. |
| Números conferidos nos testes | `PainelTest` compara o painel com `/api/chamados/contagem`, `/api/tecnicos` e `/api/relatorios/sla`. |

## Passos técnicos

- [x] Criar `PainelRepository`, `PainelService` e `PainelController` em `relatorio/internal`.
- [x] Criar a porta `identidade.api.TecnicosAtivosConsulta` e a implementação em `identidade/internal`.
- [x] Incluir `/api/painel` na regra de rota de GESTOR do módulo `relatorio`.
- [x] Escrever `PainelTest` e acrescentar a rota em `AcessoPorRotaTest`.
- [x] Atualizar `docs/openapi.json`.

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Carga por técnico | Reaproveita `ChamadosDoTecnico` e uma porta nova só para listar os técnicos ativos | A regra de "não finalizado" fica num lugar só e os números são idênticos aos de `/api/tecnicos`. |
| Sem paginação na carga | O painel lista todos os técnicos ativos | `/api/tecnicos` pagina para escolher técnico; o painel precisa do quadro completo. |
| Uma contagem por técnico | Uma consulta por técnico ativo | Mesma escolha de `/api/tecnicos`; uma consulta agrupada na porta se pesar. |
| Ciclo corrente | Relógio com `ativo = true` | A V10 garante um relógio ativo por tipo e chamado; os de ciclos anteriores ficam inativos. |
| Violação | `violado_em is not null` | A V10 grava `violado_em` igual a `vence_em` na detecção (RN-67). |
| Cumprimento | Apenas `geral()` do relatório | Evita reescrever a regra do percentual; só aparecem os relógios que têm apuração na janela. |
| Sem migração | Nenhum índice novo | `chamado_estado_idx` e `relogio_sla_ativo_uk` atendem as consultas. |
| Resolvidos no gráfico | Cada `MUDANCA_ESTADO` com `dados ->> 'para' = 'RESOLVIDO'` no histórico | O histórico é imutável: os dias passados não mudam. O `resolvido_em` do chamado é zerado na reabertura. Chamado reaberto e resolvido de novo conta duas vezes. |
| Janela do gráfico | 7 dias fechados no dia local, de 00:00 de 6 dias atrás até o fim de hoje | Mesma janela que o gráfico do front já desenhava; o dia é o do fuso da aplicação, não UTC. |
| Sem índice para o gráfico | Nenhum índice novo em `chamado.aberto_em` ou `chamado_historico.ocorrido_em` | Volume atual pequeno; criar índice se a consulta pesar. |
| Nome do arquivo de teste | `PainelTest` em `integration/` | O CI só roda `unit/` e `integration/`. |

## Como verificar

Ver `docs/testes/relatorio/relatorio-03-painel-gestor.md`.
