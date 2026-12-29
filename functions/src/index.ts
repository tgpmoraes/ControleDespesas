import {onSchedule} from "firebase-functions/v2/scheduler";
import {onCall, HttpsError} from "firebase-functions/v2/https";
import {logger} from "firebase-functions";
import * as admin from "firebase-admin";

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
 * Calcula o período de início e fim para um mês/fonte usando um único dia
 * (sem histórico). Usado apenas para fontes de débito (diaInicioCiclo nulo).
 * @param {number} ano - Ano do período
 * @param {number} mes - Mês do período (1..12)
 * @param {number | null} diaInicioCiclo - Dia de início do ciclo da fonte
 * @return {{inicio: number, fim: number}} Período calculado em milissegundos
 */
function calcularPeriodo(
  ano: number,
  mes: number,
  diaInicioCiclo: number | null
): {inicio: number; fim: number} {
  const inicioDate = new Date();
  const fimDate = new Date();

  if (diaInicioCiclo == null) {
    inicioDate.setFullYear(ano, mes - 1, 1);
    inicioDate.setHours(0, 0, 0, 0);

    fimDate.setTime(inicioDate.getTime());
    fimDate.setMonth(fimDate.getMonth() + 1);
  } else {
    fimDate.setFullYear(ano, mes - 1, diaInicioCiclo);
    fimDate.setHours(0, 0, 0, 0);

    inicioDate.setTime(fimDate.getTime());
    inicioDate.setMonth(inicioDate.getMonth() - 1);
  }

  return {inicio: inicioDate.getTime(), fim: fimDate.getTime()};
}

/**
 * Histórico de diaInicioCiclo por fonte/ano/mes, na coleção "ciclosFonte".
 * Espelha exatamente o CicloFonteRepository.kt do Android: cada mês tem sua
 * própria linha, então mudar o dia hoje não recalcula meses já fechados.
 * @param {string} fonteId - Id da fonte
 * @param {number} ano - Ano do ciclo
 * @param {number} mes - Mês do ciclo (1..12)
 * @return {Promise<number | null>} diaInicioCiclo salvo, ou null se não existir
 */
async function buscarCicloFonte(
  fonteId: string,
  ano: number,
  mes: number
): Promise<number | null> {
  const mesFormatado = String(mes).padStart(2, "0");
  const doc = await db
    .collection("ciclosFonte")
    .doc(`${fonteId}_${ano}_${mesFormatado}`)
    .get();

  if (!doc.exists) return null;

  const dia = doc.data()?.diaInicioCiclo;
  return typeof dia === "number" ? dia : null;
}

/**
 * Garante que exista uma linha de ciclo para fonteId/ano/mes. Se não
 * existir, repete o diaInicioCiclo do mês anterior (ou usa diaFallback —
 * o diaInicioCiclo atual da fonte — na primeira vez / migração) e grava.
 * @param {string} fonteId - Id da fonte
 * @param {number} diaFallback - diaInicioCiclo atual da fonte (bootstrap)
 * @param {number} ano - Ano do ciclo
 * @param {number} mes - Mês do ciclo (1..12)
 * @return {Promise<number>} diaInicioCiclo vigente para ano/mes
 */
async function garantirCicloFonte(
  fonteId: string,
  diaFallback: number,
  ano: number,
  mes: number
): Promise<number> {
  const existente = await buscarCicloFonte(fonteId, ano, mes);
  if (existente != null) return existente;

  const anoAnterior = mes === 1 ? ano - 1 : ano;
  const mesAnterior = mes === 1 ? 12 : mes - 1;
  const anterior = await buscarCicloFonte(fonteId, anoAnterior, mesAnterior);
  const dia = anterior ?? diaFallback;

  const mesFormatado = String(mes).padStart(2, "0");
  await db
    .collection("ciclosFonte")
    .doc(`${fonteId}_${ano}_${mesFormatado}`)
    .set({fonteId, ano, mes, diaInicioCiclo: dia});

  return dia;
}

/**
 * Calcula o período (início, fim) de uma fonte para ano/mes usando o
 * histórico em "ciclosFonte": o dia do PRÓPRIO mês fecha o ciclo, e o dia
 * do mês ANTERIOR abre — criando as linhas que faltarem (equivalente a
 * "quando virar o mês, gerar uma nova linha repetindo o dia anterior").
 * @param {string} fonteId - Id da fonte
 * @param {number | null} diaInicioCicloFonte - diaInicioCiclo atual da fonte
 * @param {number} ano - Ano do período
 * @param {number} mes - Mês do período (1..12)
 * @return {Promise<{inicio: number, fim: number}>} Período calculado
 */
async function calcularPeriodoComHistorico(
  fonteId: string,
  diaInicioCicloFonte: number | null,
  ano: number,
  mes: number
): Promise<{inicio: number; fim: number}> {
  if (diaInicioCicloFonte == null) {
    return calcularPeriodo(ano, mes, null);
  }

  const anoAnterior = mes === 1 ? ano - 1 : ano;
  const mesAnterior = mes === 1 ? 12 : mes - 1;

  const diaFim = await garantirCicloFonte(
    fonteId, diaInicioCicloFonte, ano, mes
  );
  const diaInicio = await garantirCicloFonte(
    fonteId, diaInicioCicloFonte, anoAnterior, mesAnterior
  );

  const fimDate = new Date();
  fimDate.setFullYear(ano, mes - 1, diaFim);
  fimDate.setHours(0, 0, 0, 0);

  const inicioDate = new Date();
  inicioDate.setTime(fimDate.getTime());
  inicioDate.setMonth(inicioDate.getMonth() - 1);
  inicioDate.setDate(diaInicio);
  inicioDate.setHours(0, 0, 0, 0);

  return {inicio: inicioDate.getTime(), fim: fimDate.getTime()};
}

/**
 * Fecha um mês específico: soma as despesas de cada fonte no período de
 * ciclo correspondente (usando o histórico em "ciclosFonte") e atualiza o
 * saldo acumulado de cada classificação em "conta_corrente".
 *
 * Extraído para uma função própria (em vez de só existir dentro do
 * schedule) para poder ser chamado tanto automaticamente (todo dia 1º,
 * fechando o mês anterior) quanto manualmente, via
 * [reprocessarFechamentoMensal], depois de corrigir um diaInicioCiclo em
 * "ciclosFonte" que só ficou disponível (pela operadora do cartão) depois
 * do fechamento automático já ter rodado.
 * @param {number} ano - Ano do mês a fechar
 * @param {number} mes - Mês a fechar (1..12)
 * @return {Promise<{despesasConsideradas: number,
 *   classificacoesAtualizadas: number}>} Resumo da execução
 */
async function executarFechamentoMensal(
  ano: number,
  mes: number
): Promise<{
  despesasConsideradas: number;
  classificacoesAtualizadas: number;
}> {
  logger.info(`Fechando mês: ${mes}/${ano}`);

  const fontesSnap = await db.collection("fontes").get();
  const fontes = fontesSnap.docs.map((doc) => ({
    id: doc.id,
    diaInicioCiclo:
      (doc.data().diaInicioCiclo as number) ?? null,
  }));

  const classSnap = await db.collection("classificacoes").get();
  const classificacoes = classSnap.docs.map((doc) => ({
    id: doc.id,
    metaMensal: doc.data().metaMensal as number,
  }));

  logger.info(
    `Fontes: ${fontes.length} | ` +
    `Classificações: ${classificacoes.length}`
  );

  const periodosPorFonte = new Map<
    string, {inicio: number; fim: number}
  >();

  for (const fonte of fontes) {
    const periodo = await calcularPeriodoComHistorico(
      fonte.id, fonte.diaInicioCiclo, ano, mes
    );
    periodosPorFonte.set(fonte.id, periodo);
  }

  const periodoFallback = calcularPeriodo(ano, mes, null);

  const todosPeriodos = Array.from(periodosPorFonte.values());

  const inicioGlobal =
    todosPeriodos.length > 0 ?
      Math.min(...todosPeriodos.map((p) => p.inicio)) :
      periodoFallback.inicio;

  const fimGlobal =
    todosPeriodos.length > 0 ?
      Math.max(...todosPeriodos.map((p) => p.fim)) :
      periodoFallback.fim;

  const despesasSnap = await db
    .collection("despesas")
    .where("data", ">=", inicioGlobal)
    .where("data", "<", fimGlobal)
    .get();

  logger.info(
    `Despesas encontradas no período global: ${despesasSnap.size}`
  );

  const despesas = despesasSnap.docs.map((doc) => ({
    classificacaoId: doc.data().classificacaoId as string | null,
    fonteId: doc.data().fonteId as string | null,
    valor: doc.data().valor as number,
    data: doc.data().data as number,
  }));

  const despesasValidas = despesas.filter((despesa) => {
    const fonte = fontes.find((f) => f.id === despesa.fonteId);

    const periodo = fonte?.diaInicioCiclo != null ?
      periodosPorFonte.get(fonte.id) ?? periodoFallback :
      periodoFallback;

    return despesa.data >= periodo.inicio &&
      despesa.data < periodo.fim;
  });

  logger.info(
    `Despesas válidas após filtro de ciclo: ${despesasValidas.length}`
  );

  const totalPorClassificacao = new Map<string, number>();
  for (const despesa of despesasValidas) {
    const chave = despesa.classificacaoId ?? "sem_classificacao";
    totalPorClassificacao.set(
      chave,
      (totalPorClassificacao.get(chave) ?? 0) + despesa.valor
    );
  }

  const batch = db.batch();
  const agora = Date.now();

  for (const classificacao of classificacoes) {
    const totalGasto =
      totalPorClassificacao.get(classificacao.id) ?? 0;

    const contaRef = db
      .collection("conta_corrente")
      .doc(classificacao.id);

    const contaSnap = await contaRef.get();
    const saldoAtual: number = contaSnap.exists ?
      (contaSnap.data()?.saldo as number) ?? 0 :
      0;

    const novoSaldo =
      saldoAtual + classificacao.metaMensal - totalGasto;

    logger.info(
      `Classificação ${classificacao.id}: ` +
      `saldo anterior=${saldoAtual} | ` +
      `meta=${classificacao.metaMensal} | ` +
      `gasto=${totalGasto} | ` +
      `novo saldo=${novoSaldo}`
    );

    batch.set(
      contaRef,
      {
        classificacaoId: classificacao.id,
        saldo: novoSaldo,
        ultimoFechamento: agora,
      },
      {merge: true}
    );
  }

  await batch.commit();

  return {
    despesasConsideradas: despesasValidas.length,
    classificacoesAtualizadas: classificacoes.length,
  };
}

export const fecharMesContaCorrente = onSchedule(
  {
    schedule: "30 3 1 * *",
    timeZone: "America/Sao_Paulo",
    region: "us-central1",
  },
  async () => {
    logger.info("Início da execução: fecharMesContaCorrente");

    try {
      const agora = new Date();

      const anoFechado =
        agora.getMonth() === 0 ?
          agora.getFullYear() - 1 :
          agora.getFullYear();
      const mesFechado =
        agora.getMonth() === 0 ? 12 : agora.getMonth();

      const resultado = await executarFechamentoMensal(
        anoFechado, mesFechado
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
 * Reprocessa manualmente o fechamento de um mês específico (recalcula o
 * saldo em "conta_corrente" a partir das despesas e do histórico em
 * "ciclosFonte"). Use depois de corrigir um diaInicioCiclo que ainda
 * estava "no chute" (copiado do mês anterior) quando o fechamento
 * automático do dia 1º já tinha rodado.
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
      mes < 1 || mes > 12
    ) {
      throw new HttpsError(
        "invalid-argument",
        "Informe 'ano' e 'mes' (1 a 12) numéricos. " +
        "Exemplo: { \"ano\": 2026, \"mes\": 11 }"
      );
    }

    logger.info(`Reprocessamento manual solicitado para ${mes}/${ano}`);

    const resultado = await executarFechamentoMensal(ano, mes);

    return {
      ok: true,
      ano,
      mes,
      ...resultado,
    };
  }
);
