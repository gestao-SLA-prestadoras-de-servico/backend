# [auditoria - 02] Consultar a trilha de auditoria

> Requisitos: RF-40, RN-122, RN-124, RN-125, RN-130 · Depende de: [auditoria - 01]

## Contexto

A trilha era gravada e expurgada, mas ninguém conseguia lê-la: não havia endpoint de consulta, e a tela do gestor mostrava dados de demonstração. Esta task entrega a consulta, só para o gestor, com os filtros da RF-40 (usuário, entidade e período), paginada no servidor. A leitura não altera nada: a tabela segue imutável (RN-124).

## Problemática: critério de aceite × solução

| Critério de aceite | Como foi resolvido |
| --- | --- |
| Só o gestor consulta (RN-125) | `AuditoriaRegrasAcesso` (`/api/auditoria`, `/api/auditoria/**` para `GESTOR`) mais `@PreAuthorize("hasRole('GESTOR')")` no controller. Técnico e cliente recebem 403, sem token 401. O papel vem do token (RN-130). |
| Filtros por usuário, entidade e período (RF-40) | Parâmetros opcionais e combináveis: `ator` (sub), `atorTipo` (`SISTEMA` para as rotinas), `entidade`, `operacao`, `de` e `ate` (inclusivos). |
| Paginação | `page` e `size` (padrão 20, máximo 100), resposta `PagedModel`. Ordem fixa: `ocorrido_em desc, id desc`. |
| Quem fez, o quê, quando e sobre qual entidade (RN-122) | A resposta traz `ator` (tipo, sub, nome, perfil), `operacao`, `entidade` (tipo, id, rótulo), `chamado` (id, número, título) e `dados`. |
| A consulta não altera a trilha (RN-124) | Só `select`. O repositório de gravação segue sem leitura, alteração nem remoção. |

## Passos técnicos realizados

- [x] **`GET /api/auditoria`** (`AuditoriaController`): valida `de <= ate` (400), `page >= 0` e `size >= 1` (400); enum ou UUID inválido também dá 400.
- [x] **`ConsultaAuditoria`** (`auditoria.internal`): SQL dinâmico com `JdbcClient`, só com as condições dos filtros informados; uma consulta de dados e uma de contagem.
- [x] **Portas em `auditoria.api`** para nomes e números de chamado: `NomesDeUsuarios` (por `sub` e por id local), implementada por `identidade.internal.NomesDeUsuariosService`, e `ReferenciasDeChamados`, implementada por `chamado.internal.ReferenciasDeChamadosService`. A página inteira resolve nomes em lote (uma chamada por porta, sem N+1).
- [x] **`ConsultaAuditoriaService`** junta a página, os nomes e as referências. Usuário ou chamado que já não existe deixa `nome`, `rotulo` e `chamado` nulos; o registro continua legível.
- [x] **Contrato**: `docs/openapi.json` regenerado (`make regenerar-contratos`).

## Decisões

| Tema | Decisão | Motivo |
| --- | --- | --- |
| Nomes e número do chamado | Porta definida no `auditoria` e implementada por `identidade` e `chamado` | Os dois módulos já importam `auditoria.api` para registrar. Se o `auditoria` importasse o `identidade` ou o `chamado`, formaria ciclo e o `ModularidadeTest` reprovaria. É o mesmo padrão do `ChamadosDoTecnico`. |
| Como consultar | `JdbcClient` em classe separada, dentro do módulo | `JpaSpecificationExecutor` no repositório atual exporia `delete(Specification)` e quebraria a regra "só inserção". O `ExpurgoAuditoria` já usa `JdbcClient` no módulo. |
| Ordem | Fixa, mais recente primeiro, sem `sort` | Uma trilha se lê em ordem cronológica inversa. O `id` desempata registros do mesmo instante. |
| Conteúdo de `dados` | Devolvido sem tradução | O texto em português fica no front. Os registros são imutáveis por 5 anos e não devem carregar redação. |
| Violação de SLA | Não é auditada, e a consulta não a inventa | A RN-121 não a lista; ela fica no histórico do chamado. |
| `rotulo` da entidade | `#número` para chamado e nome para usuário; nulo nas demais | Só esses dois têm rótulo legível hoje; o front cai no tipo mais o começo do id. |

## Atenção ao atualizar um ambiente existente

Sem migração e sem variável nova. O endpoint passa a existir na próxima subida do backend. Um ambiente com poucos registros mostra uma trilha curta: ela só cresce com o uso real (abrir, atribuir, atender, reabrir etc.).

## Como verificar

Ver `docs/testes/auditoria/auditoria-02-consultar-trilha.md` e a seção 6A de `docs/plano-testes-manuais.md`.
