package com.fiap.mecanica.atendimento.domain.saga;

import com.fiap.mecanica.atendimento.domain.MotivoCancelamento;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static com.fiap.mecanica.atendimento.domain.saga.EstadoSaga.*;
import static com.fiap.mecanica.atendimento.domain.saga.EventoSaga.*;
import static org.assertj.core.api.Assertions.assertThat;

class SagaTest {

    private static final Instant AGORA = Instant.parse("2026-12-24T12:00:00Z");
    private static final PrazosSaga PRAZOS = new PrazosSaga(Duration.ofHours(24), Duration.ofMinutes(5), 3);

    private static final Map<EstadoSaga, Map<EventoSaga, EstadoSaga>> TRANSICOES = Map.of(
            DIAGNOSTICO, Map.of(DIAGNOSTICO_INICIADO, DIAGNOSTICO, DIAGNOSTICO_CONCLUIDO, RESERVANDO_INSUMOS),
            RESERVANDO_INSUMOS, Map.of(INSUMOS_RESERVADOS, GERANDO_ORCAMENTO, INSUMOS_INSUFICIENTES, CANCELANDO_EXECUCAO),
            GERANDO_ORCAMENTO, Map.of(ORCAMENTO_ENVIADO, AGUARDANDO_PAGAMENTO, ORCAMENTO_FALHOU, CANCELANDO_EXECUCAO),
            AGUARDANDO_PAGAMENTO, Map.of(PAGAMENTO_CONFIRMADO, REPARO, PAGAMENTO_RECUSADO, CANCELANDO_COBRANCA),
            REPARO, Map.of(REPARO_CONCLUIDO, CONCLUIDA, REPARO_FALHOU, ESTORNANDO),
            CANCELANDO_COBRANCA, Map.of(COBRANCA_CANCELADA, CANCELANDO_EXECUCAO, PAGAMENTO_CONFIRMADO, ESTORNANDO),
            ESTORNANDO, Map.of(PAGAMENTO_ESTORNADO, CANCELANDO_EXECUCAO, ESTORNO_FALHOU, FALHA_COMPENSACAO),
            CANCELANDO_EXECUCAO, Map.of(EXECUCAO_CANCELADA, COMPENSADA, PAGAMENTO_CONFIRMADO, ESTORNANDO),
            COMPENSADA, Map.of(PAGAMENTO_CONFIRMADO, ESTORNANDO),
            FALHA_COMPENSACAO, Map.of(PAGAMENTO_CONFIRMADO, ESTORNANDO));

    @ParameterizedTest
    @EnumSource(EstadoSaga.class)
    void deveAceitarSomenteOsEventosPrevistosEmCadaEstado(EstadoSaga estado) {
        Map<EventoSaga, EstadoSaga> resultado = new HashMap<>();
        for (EventoSaga evento : EventoSaga.values()) {
            Saga saga = saga(estado, MotivoCancelamento.ORCAMENTO_RECUSADO);
            if (saga.receber(evento, "pag-1", AGORA, PRAZOS)) {
                resultado.put(evento, saga.getEstado());
            } else {
                assertThat(saga).usingRecursiveComparison()
                        .isEqualTo(saga(estado, MotivoCancelamento.ORCAMENTO_RECUSADO));
            }
        }

        assertThat(resultado).isEqualTo(TRANSICOES.getOrDefault(estado, Map.of()));
    }

    @ParameterizedTest
    @CsvSource({
            "RESERVANDO_INSUMOS, INSUMOS_INSUFICIENTES, INSUMO_INSUFICIENTE",
            "GERANDO_ORCAMENTO, ORCAMENTO_FALHOU, FALHA_COBRANCA",
            "AGUARDANDO_PAGAMENTO, PAGAMENTO_RECUSADO, PAGAMENTO_RECUSADO",
            "REPARO, REPARO_FALHOU, FALHA_REPARO"
    })
    void deveGuardarOMotivoDaCompensacao(EstadoSaga estado, EventoSaga evento, MotivoCancelamento motivo) {
        Saga saga = saga(estado, null);

        saga.receber(evento, null, AGORA, PRAZOS);

        assertThat(saga.getMotivo()).isEqualTo(motivo);
    }

    @Test
    void deveUsarOPrazoDePagamentoEnviadoNaCobranca() {
        Saga saga = saga(RESERVANDO_INSUMOS, null);
        saga.receber(INSUMOS_RESERVADOS, null, AGORA, PRAZOS);
        assertThat(saga.getPagamentoExpiraEm()).isEqualTo(AGORA.plus(PRAZOS.pagamento()));
        assertThat(saga.getPrazo()).isEqualTo(AGORA.plus(PRAZOS.etapa()));

        saga.receber(ORCAMENTO_ENVIADO, null, AGORA.plusSeconds(60), PRAZOS);

        assertThat(saga.getPrazo()).isEqualTo(AGORA.plus(PRAZOS.pagamento()));
    }

    @ParameterizedTest
    @EnumSource(value = EstadoSaga.class, names = {"DIAGNOSTICO", "REPARO", "CONCLUIDA", "COMPENSADA", "FALHA_COMPENSACAO"})
    void naoDeveVencerEstadoSemPrazo(EstadoSaga estado) {
        assertThat(saga(estado, null).vencerPrazo(AGORA.plus(Duration.ofDays(365)), PRAZOS)).isFalse();
    }

    @Test
    void deveExpirarOPagamentoSomenteDepoisDoPrazo() {
        Saga saga = saga(AGUARDANDO_PAGAMENTO, null, AGORA);

        assertThat(saga.vencerPrazo(AGORA.minusMillis(1), PRAZOS)).isFalse();
        assertThat(saga.vencerPrazo(AGORA, PRAZOS)).isTrue();

        assertThat(saga.getEstado()).isEqualTo(CANCELANDO_COBRANCA);
        assertThat(saga.getMotivo()).isEqualTo(MotivoCancelamento.PAGAMENTO_EXPIRADO);
    }

    @ParameterizedTest
    @CsvSource({
            "RESERVANDO_INSUMOS, CANCELANDO_EXECUCAO, INSUMO_INSUFICIENTE",
            "GERANDO_ORCAMENTO, CANCELANDO_COBRANCA, FALHA_COBRANCA",
            "CANCELANDO_COBRANCA, FALHA_COMPENSACAO, ORCAMENTO_RECUSADO",
            "ESTORNANDO, FALHA_COMPENSACAO, ORCAMENTO_RECUSADO",
            "CANCELANDO_EXECUCAO, FALHA_COMPENSACAO, ORCAMENTO_RECUSADO"
    })
    void deveReenviarTresVezesEDepoisCompensarOuFalhar(EstadoSaga estado, EstadoSaga destino, MotivoCancelamento motivo) {
        Instant relogio = AGORA;
        Saga saga = saga(estado, MotivoCancelamento.ORCAMENTO_RECUSADO, relogio);

        for (int reenvio = 1; reenvio <= PRAZOS.maxReenvios(); reenvio++) {
            assertThat(saga.vencerPrazo(relogio, PRAZOS)).isTrue();
            assertThat(saga.getEstado()).isEqualTo(estado);
            assertThat(saga.getReenvios()).isEqualTo(reenvio);
            assertThat(saga.vencerPrazo(relogio, PRAZOS)).isFalse();
            relogio = relogio.plus(PRAZOS.etapa());
        }
        assertThat(saga.vencerPrazo(relogio, PRAZOS)).isTrue();

        assertThat(saga.getEstado()).isEqualTo(destino);
        assertThat(saga.getMotivo()).isEqualTo(motivo);
        assertThat(saga.getReenvios()).isZero();
    }

    @Test
    void deveRecusarSomenteEnquantoAguardaPagamento() {
        Saga saga = saga(AGUARDANDO_PAGAMENTO, null);

        assertThat(saga.recusarOrcamento(AGORA, PRAZOS)).isTrue();
        assertThat(saga.getEstado()).isEqualTo(CANCELANDO_COBRANCA);
        assertThat(saga.getMotivo()).isEqualTo(MotivoCancelamento.ORCAMENTO_RECUSADO);
        assertThat(saga.recusarOrcamento(AGORA, PRAZOS)).isFalse();
    }

    @Test
    void deveRetomarOReparoQuandoOPagamentoVenceACorridaComAExpiracao() {
        Saga saga = saga(CANCELANDO_COBRANCA, MotivoCancelamento.PAGAMENTO_EXPIRADO);

        assertThat(saga.receber(PAGAMENTO_CONFIRMADO, "pag-1", AGORA, PRAZOS)).isTrue();

        assertThat(saga.getEstado()).isEqualTo(REPARO);
        assertThat(saga.getMotivo()).isNull();
        assertThat(saga.getPrazo()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = MotivoCancelamento.class, names = {"ORCAMENTO_RECUSADO", "PAGAMENTO_RECUSADO", "FALHA_COBRANCA"})
    void deveEstornarQuandoOPagamentoApareceDuranteOutroCancelamento(MotivoCancelamento motivo) {
        Saga saga = saga(CANCELANDO_COBRANCA, motivo);

        saga.receber(PAGAMENTO_CONFIRMADO, "pag-1", AGORA, PRAZOS);

        assertThat(saga.getEstado()).isEqualTo(ESTORNANDO);
        assertThat(saga.getMotivo()).isEqualTo(motivo);
    }

    @Test
    void deveEstornarPagamentoTardioEIgnorarARepeticaoDoMesmoPagamento() {
        Saga saga = saga(CANCELANDO_EXECUCAO, MotivoCancelamento.PAGAMENTO_EXPIRADO);
        saga.receber(EXECUCAO_CANCELADA, null, AGORA, PRAZOS);
        Instant encerramento = saga.getEncerradaEm();

        assertThat(saga.receber(PAGAMENTO_CONFIRMADO, "pag-1", AGORA.plusSeconds(60), PRAZOS)).isTrue();
        assertThat(saga.getEstado()).isEqualTo(ESTORNANDO);
        saga.receber(PAGAMENTO_ESTORNADO, "pag-1", AGORA.plusSeconds(90), PRAZOS);

        assertThat(saga.getEstado()).isEqualTo(COMPENSADA);
        assertThat(saga.getEncerradaEm()).isEqualTo(encerramento);
        assertThat(saga.receber(PAGAMENTO_CONFIRMADO, "pag-1", AGORA.plusSeconds(99), PRAZOS)).isFalse();
        assertThat(saga.receber(PAGAMENTO_CONFIRMADO, "pag-2", AGORA.plusSeconds(99), PRAZOS)).isTrue();
    }

    @Test
    void deveMedirADuracaoAteOEncerramento() {
        Saga saga = saga(REPARO, null);

        saga.receber(REPARO_CONCLUIDO, null, AGORA.plusSeconds(120), PRAZOS);

        assertThat(saga.duracao()).isEqualTo(Duration.ofSeconds(120));
    }

    private Saga saga(EstadoSaga estado, MotivoCancelamento motivo) {
        return saga(estado, motivo, null);
    }

    private Saga saga(EstadoSaga estado, MotivoCancelamento motivo, Instant prazo) {
        return Saga.builder().osId("os-1").iniciadaEm(AGORA).estado(estado).motivo(motivo).prazo(prazo).build();
    }
}
