"""Conferência de notificações e drenagem depois de cada patamar."""

import time
from collections import defaultdict
from urllib.parse import urlencode

ASSUNTO = "[FlowSLA] Primeiro posicionamento"


def emails(get):
    inicio = 0
    conferidos = set()
    while True:
        pagina = get("/api/v1/messages?" + urlencode({"start": inicio, "limit": 100}))
        itens = pagina["messages"] or []
        for item in itens:
            if item["ID"] not in conferidos:
                conferidos.add(item["ID"])
                if item["Subject"].startswith(ASSUNTO):
                    yield item
        inicio += len(itens)
        if not itens or inicio >= pagina["total"]:
            return


def notificacoes(get, token):
    pagina = 0
    conferidas = set()
    while True:
        resposta = get(f"/notificacoes?size=100&page={pagina}", token=token)
        for item in resposta["itens"]:
            if item["id"] not in conferidas:
                conferidas.add(item["id"])
                if item["tipo"] == "ATRIBUICAO":
                    yield item
        pagina += 1
        if pagina >= resposta["totalPaginas"]:
            return


def conferir(operacoes, empresas, correio, internas):
    por_assunto = defaultdict(list)
    por_chamado = defaultdict(list)
    for mensagem in correio:
        por_assunto[mensagem["Subject"]].append(mensagem)
    for indice, itens in enumerate(internas):
        for item in itens:
            por_chamado[item["chamadoId"]].append((indice, item))

    resultado = []
    for operacao in operacoes:
        nome = operacao["operacao"]
        if not operacao["aceito"] or nome not in ("posicionamento", "atribuicao"):
            continue
        indice = operacao["empresa"]
        if nome == "posicionamento":
            assunto = f'{ASSUNTO} — #{operacao["numero"]} — {operacao["titulo"]}'
            mensagens = por_assunto[assunto]
            ids = [m["ID"] for m in mensagens]
            incorretas = [m["ID"] for m in mensagens
                          if [d["Address"] for d in m["To"]] != [empresas[indice]["emailContato"]]]
        else:
            mensagens = por_chamado[operacao["chamadoId"]]
            ids = [m["id"] for _, m in mensagens]
            incorretas = [m["id"] for destinatario, m in mensagens if destinatario != indice
                          or m["numeroChamado"] != f'#{operacao["numero"]}' or m["titulo"] != operacao["titulo"]]
        resultado.append({
            "operacaoId": operacao["operacaoId"], "chamadoId": operacao["chamadoId"], "operacao": nome,
            "entregas": ids, "ausente": not ids, "duplicada": len(ids) > 1, "incorretas": incorretas,
        })
    return resultado


def drenar(observar, fim_trafego, limite):
    """Confirma a drenagem por mais de um ciclo de estatísticas do RabbitMQ."""
    prazo = time.monotonic() + max(0, limite - (time.time() - fim_trafego))
    estavel = None
    falhas_fila = {}
    leituras = []
    erro = None
    resultado = {"entregas": [], "outbox": None, "filas": None}
    while time.monotonic() < prazo:
        try:
            resultado = observar(prazo)
            erro = None
            for fila in resultado["filas"]:
                if fila["nome"].endswith(".dlq") and fila["mensagens"]:
                    falhas_fila[fila["nome"]] = max(falhas_fila.get(fila["nome"], 0), fila["mensagens"])
            segundos = round(max(0, time.time() - fim_trafego), 3)
            ocupada = resultado["outbox"]["pendentes"] or any(
                fila["mensagens"] for fila in resultado["filas"] if not fila["nome"].endswith(".dlq"))
            ausentes = sum(item["ausente"] for item in resultado["entregas"])
            leituras.append({"segundos": segundos, "outbox": resultado["outbox"], "filas": resultado["filas"],
                             "ausentes": ausentes})
            if not ocupada and not ausentes:
                if estavel is None:
                    estavel = segundos
                elif segundos - estavel >= 5:
                    falhas_entrega = any(item["duplicada"] or item["incorretas"] for item in resultado["entregas"])
                    return {**resultado, "leituras": leituras, "segundos": estavel, "confirmadaEmSegundos": segundos,
                            "filasDeFalha": falhas_fila, "ok": not falhas_fila and not falhas_entrega}
            else:
                estavel = None
        except (OSError, ValueError, RuntimeError) as falha:
            erro = str(falha)
            estavel = None
            leituras.append({"segundos": round(max(0, time.time() - fim_trafego), 3), "erro": erro})
        time.sleep(max(0, min(2, prazo - time.monotonic())))
    return {**resultado, "leituras": leituras, "segundos": None, "confirmadaEmSegundos": None,
            "filasDeFalha": falhas_fila, "limiteSegundos": limite, "erro": erro, "ok": False}
