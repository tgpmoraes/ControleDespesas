import {onSchedule} from "firebase-functions/v2/scheduler";
import {onCall, HttpsError} from "firebase-functions/v2/https";
import {logger} from "firebase-functions";
import * as admin from "firebase-admin";
import {
  CicloRegistrado,
  ClassificacaoFechamento,
  ContaCorrente,
  DespesaFechamento,
  ErroFechamento,
  FonteFechamento,
  FUSO_PADRAO,
  Periodo,
  ReceitaFechamento,
  RegistroFechamento,
  RessarcimentoFechamento,
  calcularPeriodo,
  calcularPeriodoCiclo,
  compararMes,
  diaCicloVigente,
  filtrarDespesasDoPeriodo,
  idFechamento,
  intervaloDeBusca,
  lerRegistroFechamento,
  MesAno,
  mesAnterior,
  mesNoFuso,
  planejarFechamento,
  somarCreditos,
  somarCreditosReceitas,
  somarGastos,
  somarRessarcimentos,
} from "./fechamento";

admin.initializeApp();

const db = admin.firestore();

export const gerarDespesasRecorrentesMensal = onSchedule(
  {
    schedule: "0 3 1 * *",
    timeZone: "America/Sao_Paulo",
    region: "us-central1",
  },
  async () => {
    logger.info("Início da execução: gerarDespesasRecorrentesMensal");

    try {
      const snapshot = await db
        .collection("despesas_recorrentes")
        .where("ativa", "==", true)
        .get();

      logger.info(`Recorrências encontradas: ${snapshot.size}`);

      if (snapshot.empty) {
        logger.info("Nenhuma recorrência ativa.");
        return;
      }

      const batch = db.batch();

      snapshot.forEach((doc) => {
        const data = doc.data();

        if (data.valor == null || data.fonteId == null) {
          logger.warn(`Recorrência ignorada: ${doc.id}`);
          return;
        }

        batch.set(db.collection("despesas").doc(), {
          classificacaoId: data.classificacaoId,
          classificacaoNome: data.classificacaoNome ?? "",
          descricao: data.descricao ?? "Despesa recorrente",
          fonteId: data.fonteId,
          valor: data.valor,
          parcelaAtual: 1,
          totalParcelas: 1,
          recorrenteId: doc.id,
          data: Date.now(),
          id: "",
        });
      });

      await batch.commit();

      logger.info("Execução concluída com sucesso.");
    } catch (error) {
      logger.error("Erro ao executar gerarDespesasRecorrentesMensal");

      if (error instanceof Error) {
        logger.error(error.message);
      } else {
        logger.error(String(error));
      }

      return;
    }
  }
);

/**
 * Lê todo o histórico de "ciclosFonte", agrupado por fonte. Usa os campos
 * do documento e, se faltarem, o formato do id
 * "{fonteId}_{ano}_{mes com 2 dígitos}".
 * @return {Promise<Map<string, CicloRegistrado[]>>} Documentos por fonte
 */
async function lerHistoricoCiclos(): Promise<Map<string, CicloRegistrado[]>> {
  const snap = await db.collection("ciclosFonte").get();
  const porFonte = new Map<string, CicloRegistrado[]>();
  for (const doc of snap.docs) {
    const d = doc.data();
    const partes = /^(.+)_(\d{4})_(\d{2})$/.exec(doc.id);
    const fonteId = typeof d.fonteId === "string" ? d.fonteId : partes?.[1];
    const ano = typeof d.ano === "number" ? d.ano : Number(partes?.[2]);
    const mes = typeof d.mes === "number" ? d.mes : Number(partes?.[3]);
    const dia = d.diaInicioCiclo;
    if (
      !fonteId || !Number.isInteger(ano) || !Number.isInteger(mes) ||
      mes < 1 || mes > 12 || typeof dia !== "number"
    ) {
      logger.warn(`ciclosFonte/${doc.id} inválido: ignorado.`);
      continue;
    }
    const lista = porFonte.get(fonteId) ?? [];
    lista.push({ano, mes, diaInicioCiclo: dia});
    porFonte.set(fonteId, lista);
  }
  return porFonte;
}

/**
 * Garante que exista uma linha de ciclo para fonteId/ano/mes. Se não
 * existir, grava o dia vigente calculado em memória (último documento
 * anterior ou, sem nenhum, o dia da fonte). Só o fechamento grava aqui:
 * assim o mês fechado fica com o dia que valeu nele.
 * @param {string} fonteId - Id da fonte
 * @param {CicloRegistrado[]} historico - Documentos da fonte (atualizado)
 * @param {number} diaFonte - diaInicioCiclo atual da fonte
 * @param {MesAno} mes - Mês do ciclo
 * @return {Promise<number>} diaInicioCiclo vigente no mês
 */
async function garantirCicloFonte(
  fonteId: string,
  historico: CicloRegistrado[],
  diaFonte: number,
  mes: MesAno
): Promise<number> {
  const existente = historico.find((c) => compararMes(c, mes) === 0);
  if (existente) return existente.diaInicioCiclo;

  const dia = diaCicloVigente(historico, diaFonte, mes);
  await db
    .collection("ciclosFonte")
    .doc(`${fonteId}_${mes.ano}_${String(mes.mes).padStart(2, "0")}`)
    .set({fonteId, ano: mes.ano, mes: mes.mes, diaInicioCiclo: dia});
  historico.push({ano: mes.ano, mes: mes.mes, diaInicioCiclo: dia});

  return dia;
}

/**
 * Calcula o período (início, fim) de uma fonte para ano/mes usando o
 * histórico em "ciclosFonte": o dia do PRÓPRIO mês fecha o ciclo, e o dia
 * do mês ANTERIOR abre, gravando as linhas que faltarem.
 * @param {string} fonteId - Id da fonte
 * @param {number | null} diaInicioCicloFonte - diaInicioCiclo atual da fonte
 * @param {CicloRegistrado[]} historico - Documentos da fonte
 * @param {number} ano - Ano do período
 * @param {number} mes - Mês do período (1..12)
 * @return {Promise<Periodo>} Período calculado
 */
async function calcularPeriodoComHistorico(
  fonteId: string,
  diaInicioCicloFonte: number | null,
  historico: CicloRegistrado[],
  ano: number,
  mes: number
): Promise<Periodo> {
  if (diaInicioCicloFonte == null) {
    return calcularPeriodo(ano, mes, null);
  }

  const anterior = mesAnterior({ano, mes});

  // Primeiro o mês anterior, para que o do próprio mês herde dele.
  const diaInicio = await garantirCicloFonte(
    fonteId, historico, diaInicioCicloFonte, anterior
  );
  const diaFim = await garantirCicloFonte(
    fonteId, historico, diaInicioCicloFonte, {ano, mes}
  );

  return calcularPeriodoCiclo(ano, mes, diaFim, diaInicio);
}

/**
 * Converte um documento de "fechamentos" no tipo usado pelo cálculo.
 * @param {admin.firestore.DocumentSnapshot} doc - Documento lido
 * @return {RegistroFechamento} Registro validado
 */
function lerRegistro(
  doc: admin.firestore.DocumentSnapshot
): RegistroFechamento {
  return lerRegistroFechamento(doc.id, doc.data() ?? {});
}

/**
 * Fecha (ou reprocessa) um mês específico, seguindo a convenção descrita
 * em fechamento.ts:
 *
 *   saldoFinal = saldoInicial(M) - gasto(M) + creditoReceitas(M)
 *                + metaCreditada
 *
 * Soma as despesas de cada fonte no período de ciclo correspondente
 * (usando o histórico em "ciclosFonte"), grava um registro por
 * classificação em "fechamentos" e atualiza "conta_corrente".
 *
 * É idempotente: se o mês já tiver registro, só recalcula o gasto e
 * propaga a diferença (veja planejarFechamento). Leituras e gravações de
 * saldos e fechamentos acontecem em uma única transação.
 *
 * Usada pelo agendamento do dia 1º (mês anterior) e por
 * [reprocessarFechamentoMensal].
 * @param {number} ano - Ano do mês a fechar
 * @param {number} mes - Mês a fechar (1..12)
 * @param {number} agora - Instante da execução, em ms
 * @return {Promise<object>} Resumo da execução
 */
async function executarFechamentoMensal(
  ano: number,
  mes: number,
  agora: number = Date.now()
): Promise<{
  modo: "fechamento" | "reprocessamento";
  despesasConsideradas: number;
  classificacoesAtualizadas: number;
  registrosGravados: number;
}> {
  logger.info(`Fechando mês: ${mes}/${ano}`);

  const fontesSnap = await db.collection("fontes").get();
  const fontes: FonteFechamento[] = fontesSnap.docs.map((doc) => ({
    id: doc.id,
    diaInicioCiclo:
      (doc.data().diaInicioCiclo as number) ?? null,
  }));

  const historicoCiclos = await lerHistoricoCiclos();
  const periodosPorFonte = new Map<string, Periodo>();
  for (const fonte of fontes) {
    const historico = historicoCiclos.get(fonte.id) ?? [];
    const periodo = await calcularPeriodoComHistorico(
      fonte.id, fonte.diaInicioCiclo, historico, ano, mes
    );
    periodosPorFonte.set(fonte.id, periodo);
  }

  const periodoFallback = calcularPeriodo(ano, mes, null);
  const busca = intervaloDeBusca(periodosPorFonte, periodoFallback);

  const despesasSnap = await db
    .collection("despesas")
    .where("data", ">=", busca.inicio)
    .where("data", "<", busca.fim)
    .get();

  logger.info(
    `Fontes: ${fontes.length} | ` +
    `Despesas encontradas no período global: ${despesasSnap.size}`
  );

  const despesas: DespesaFechamento[] = despesasSnap.docs.map((doc) => ({
    classificacaoId: (doc.data().classificacaoId as string | null) ?? null,
    fonteId: (doc.data().fonteId as string | null) ?? null,
    valor: doc.data().valor,
    data: doc.data().data as number,
  }));

  const despesasValidas = filtrarDespesasDoPeriodo(
    despesas, fontes, periodosPorFonte, periodoFallback
  );
  const gastos = somarGastos(despesasValidas);

  logger.info(
    `Despesas válidas após filtro de ciclo: ${despesasValidas.length}`
  );

  // Receitas: margem de um dia em cada ponta e filtro pelo mês civil no
  // fuso de Brasília (a data é a meia-noite local de quem lançou).
  const umDia = 24 * 60 * 60 * 1000;
  const receitasSnap = await db
    .collection("receitas")
    .where("data", ">=", periodoFallback.inicio - umDia)
    .where("data", "<", periodoFallback.fim + umDia)
    .get();
  const receitas: ReceitaFechamento[] = receitasSnap.docs.map((doc) => ({
    id: doc.id,
    data: doc.data().data,
    valorTributos: doc.data().valorTributos,
    classificacaoTributosId: doc.data().classificacaoTributosId,
  }));
  const creditos = somarCreditosReceitas(receitas, {ano, mes});
  for (const aviso of creditos.avisos) logger.warn(aviso);

  logger.info(
    `Receitas no mês: ${receitasSnap.size} | créditos por classificação: ` +
    JSON.stringify(Array.from(creditos.porClassificacao))
  );

  // Ressarcimentos: mesma janela e mesmo filtro das receitas. Entram no
  // saldo junto com o crédito das receitas (campo creditoReceitas).
  const ressarcimentosSnap = await db
    .collection("ressarcimentos")
    .where("data", ">=", periodoFallback.inicio - umDia)
    .where("data", "<", periodoFallback.fim + umDia)
    .get();
  const ressarcimentos: RessarcimentoFechamento[] =
    ressarcimentosSnap.docs.map((doc) => ({
      id: doc.id,
      data: doc.data().data,
      valor: doc.data().valor,
      classificacaoId: doc.data().classificacaoId,
    }));
  const creditosRessarcimentos = somarRessarcimentos(
    ressarcimentos, {ano, mes}
  );
  for (const aviso of creditosRessarcimentos.avisos) logger.warn(aviso);
  logger.info(
    `Ressarcimentos no mês: ${ressarcimentosSnap.size} | por classificação: ` +
    JSON.stringify(Array.from(creditosRessarcimentos.porClassificacao))
  );
  const creditosDoMes = somarCreditos(
    creditos.porClassificacao, creditosRessarcimentos.porClassificacao
  );

  const anterior = mesAnterior({ano, mes});

  const plano = await db.runTransaction(async (t) => {
    const classSnap = await t.get(db.collection("classificacoes"));
    const contasSnap = await t.get(db.collection("conta_corrente"));
    const registrosSnap = await t.get(
      db.collection("fechamentos").where("ano", ">=", anterior.ano)
    );
    const algumSnap = await t.get(db.collection("fechamentos").limit(1));

    const classificacoes: ClassificacaoFechamento[] = classSnap.docs.map(
      (doc) => ({
        id: doc.id,
        metaMensal: doc.data().metaMensal,
        ajustesMeta: doc.data().ajustesMeta,
      })
    );

    const contas = new Map<string, ContaCorrente>();
    for (const doc of contasSnap.docs) {
      contas.set(doc.id, {
        saldo: doc.data().saldo,
        ultimoFechamento: doc.data().ultimoFechamento,
      });
    }

    const resultado = planejarFechamento({
      ano,
      mes,
      agora,
      classificacoes,
      contas,
      registros: registrosSnap.docs.map(lerRegistro),
      existeAlgumRegistro: !algumSnap.empty,
      gastos,
      creditosReceitas: creditosDoMes,
    });

    for (const registro of resultado.registros) {
      t.set(
        db.collection("fechamentos").doc(
          idFechamento(registro.classificacaoId, registro.ano, registro.mes)
        ),
        registro
      );
    }

    for (const conta of resultado.contas) {
      t.set(
        db.collection("conta_corrente").doc(conta.classificacaoId),
        conta,
        {merge: true}
      );
    }

    return resultado;
  });

  for (const detalhe of plano.detalhes) logger.info(detalhe);
  for (const aviso of plano.avisos) logger.warn(aviso);

  if (plano.semClassificacao.quantidade > 0) {
    logger.warn(
      `${plano.semClassificacao.quantidade} despesa(s) sem classificação ` +
      `(ou com classificação inexistente) em ${mes}/${ano}, total ` +
      `R$ ${plano.semClassificacao.total}: não entram em nenhum saldo.`
    );
  }

  return {
    modo: plano.modo,
    despesasConsideradas: despesasValidas.length,
    classificacoesAtualizadas: plano.contas.length,
    registrosGravados: plano.registros.length,
  };
}

export const fecharMesContaCorrente = onSchedule(
  {
    schedule: "30 3 1 * *",
    timeZone: FUSO_PADRAO,
    region: "us-central1",
  },
  async () => {
    logger.info("Início da execução: fecharMesContaCorrente");

    try {
      const agora = Date.now();
      const fechado = mesAnterior(mesNoFuso(agora));

      const resultado = await executarFechamentoMensal(
        fechado.ano, fechado.mes, agora
      );

      logger.info(
        `fecharMesContaCorrente concluído: ${JSON.stringify(resultado)}`
      );
    } catch (error) {
      logger.error("Erro ao executar fecharMesContaCorrente");

      if (error instanceof Error) {
        logger.error(error.message);
      } else {
        logger.error(String(error));
      }

      return;
    }
  }
);

/**
 * Fecha ou reprocessa manualmente um mês específico.
 *
 * - Mês já fechado por esta versão (há registros em "fechamentos"):
 *   recalcula o gasto e o crédito das receitas a partir das despesas, das
 *   receitas e do histórico em "ciclosFonte", mantendo o saldo inicial e
 *   a meta creditada gravados.
 *   A diferença no saldo final é somada aos meses seguintes e ao
 *   conta_corrente.saldo, preservando ajustes manuais. Rodar de novo sem
 *   mudanças não altera nenhum saldo.
 * - Mês ainda não fechado: faz o primeiro fechamento, desde que o mês já
 *   tenha terminado e seja o seguinte ao último fechado (útil quando o
 *   agendamento do dia 1º falhou).
 * - Mês fechado pela versão antiga (sem registro em "fechamentos"):
 *   recusado com "failed-precondition", sem gravar nada.
 *
 * Uso típico: depois de corrigir um diaInicioCiclo em "ciclosFonte" que
 * ainda estava "no chute" quando o fechamento automático rodou.
 *
 * Chame pelo painel do Firebase Console:
 * Functions > reprocessarFechamentoMensal
 * > aba "Testing", com o corpo { "data": { "ano": 2026, "mes": 11 } }.
 * Não depende do app nem de tela nenhuma.
 */
export const reprocessarFechamentoMensal = onCall(
  {region: "us-central1"},
  async (request) => {
    const ano = request.data?.ano;
    const mes = request.data?.mes;

    if (
      typeof ano !== "number" ||
      typeof mes !== "number" ||
      !Number.isInteger(ano) || !Number.isInteger(mes) ||
      mes < 1 || mes > 12
    ) {
      throw new HttpsError(
        "invalid-argument",
        "Informe 'ano' e 'mes' (1 a 12) numéricos. " +
        "Exemplo: { \"ano\": 2026, \"mes\": 11 }"
      );
    }

    logger.info(`Reprocessamento manual solicitado para ${mes}/${ano}`);

    try {
      const resultado = await executarFechamentoMensal(ano, mes);

      return {
        ok: true,
        ano,
        mes,
        ...resultado,
      };
    } catch (error) {
      if (error instanceof ErroFechamento) {
        logger.warn(`Fechamento de ${mes}/${ano} recusado: ${error.message}`);
        throw new HttpsError(error.codigo, error.message);
      }
      throw error;
    }
  }
);
