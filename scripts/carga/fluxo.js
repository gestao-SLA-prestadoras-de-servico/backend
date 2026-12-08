import exec from 'k6/execution';
import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const { etapa, taxa, duracao, vus, tokens } = JSON.parse(open('/entrada/patamar.json'));
const nomes = ['abertura', 'prioridade', 'posicionamento', 'atribuicao'];
const duracoes = Object.fromEntries(nomes.map((nome) => [nome, new Trend(nome + '_ms', true)]));
const erros = new Counter('erros_http');
const iniciadas = new Counter('chamados_iniciados');
const concluidas = new Counter('chamados_concluidos');

export const options = {
    scenarios: {
        fluxo: etapa === 'smoke'
            ? { executor: 'per-vu-iterations', vus: 1, iterations: 1, maxDuration: '45s', gracefulStop: '0s' }
            : { executor: 'constant-arrival-rate', rate: taxa, timeUnit: '1s',
                duration: duracao + 's', preAllocatedVUs: vus, gracefulStop: '45s' },
    },
    summaryTrendStats: ['count', 'avg', 'med', 'p(95)', 'max'],
    thresholds: { erros_http: ['count==0'], checks: ['rate==1'] },
    discardResponseBodies: true,
    maxRedirects: 0,
};

function enviar(nome, metodo, caminho, dados, token, esperado, registro) {
    const resposta = http.request(metodo, 'http://backend-app:8080/api/chamados' + caminho, JSON.stringify(dados), {
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        tags: { name: nome },
        responseType: 'text',
        responseCallback: http.expectedStatuses(esperado),
        timeout: '10s',
    });
    const fimMs = Date.now();
    const aceito = resposta.status === esperado;
    let corpo = null;
    try {
        corpo = resposta.json();
    } catch (_) {
        // O status e o erro de transporte são registrados mesmo sem JSON.
    }
    const valido = aceito && corpo && typeof corpo.id === 'string' && Number.isInteger(corpo.numero)
        && Number.isInteger(corpo.version) && (!registro.chamadoId || corpo.id === registro.chamadoId);
    duracoes[nome].add(resposta.timings.duration);
    erros.add(aceito ? 0 : 1, { operacao: nome });
    check(resposta, { [nome + ': status esperado']: () => aceito, [nome + ': resposta válida']: () => !!valido });
    console.log(JSON.stringify({
        ...registro, operacaoId: registro.titulo + '-' + nome, operacao: nome, fimMs, aceito,
        status: resposta.status, esperado, codigoErro: corpo?.codigo || resposta.error_code || null,
        chamadoId: registro.chamadoId ?? corpo?.id ?? null,
        numero: registro.numero ?? corpo?.numero ?? null, versao: corpo?.version ?? null,
    }));
    return valido ? corpo : null;
}

export default function () {
    const iteracao = exec.scenario.iterationInTest + 1;
    const indice = (iteracao - 1) % tokens.empresas.length;
    const empresa = tokens.empresas[indice];
    const titulo = 'carga-' + etapa + '-' + iteracao;
    const registro = { iteracao, empresa: indice, titulo };

    iniciadas.add(1);
    concluidas.add(0);
    const aberto = enviar('abertura', 'POST', '', {
        contratoId: empresa.contratoId, titulo, descricao: 'Chamado sintético de carga', local: 'Unidade de ensaio',
    }, empresa.cliente, 201, registro);
    if (!aberto) return;

    const caminho = '/' + aberto.id;
    registro.chamadoId = aberto.id;
    registro.numero = aberto.numero;
    if (!enviar('prioridade', 'PUT', caminho + '/prioridade', { prioridade: 'ALTA' }, tokens.gestor, 200, registro)) return;

    const posicionado = enviar('posicionamento', 'POST', caminho + '/posicionamento', {
        texto: 'Primeiro posicionamento do ensaio de carga',
    }, tokens.gestor, 200, registro);
    if (!posicionado) return;

    const atribuido = enviar('atribuicao', 'POST', caminho + '/atribuicao', {
        tecnicoSub: empresa.tecnicoSub, version: posicionado.version,
    }, tokens.gestor, 200, registro);
    if (atribuido) concluidas.add(1);
}

export function handleSummary(dados) {
    return { '/artefatos/k6.json': JSON.stringify(dados, null, 2) };
}
