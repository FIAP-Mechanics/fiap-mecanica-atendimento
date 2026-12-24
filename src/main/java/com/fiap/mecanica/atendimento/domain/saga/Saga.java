package com.fiap.mecanica.atendimento.domain.saga;

import com.fiap.mecanica.atendimento.domain.MotivoCancelamento;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Getter
@Builder
@AllArgsConstructor
public class Saga {

    private final String osId;
    private final Instant iniciadaEm;
    private EstadoSaga estado;
    private MotivoCancelamento motivo;
    private Instant prazo;
    private int reenvios;
    private Instant pagamentoExpiraEm;
    private String pagamentoEstornadoId;
    private Instant encerradaEm;

    public static Saga iniciar(String osId, Instant agora) {
        return Saga.builder().osId(osId).iniciadaEm(agora).estado(EstadoSaga.DIAGNOSTICO).build();
    }

    /**
     * Devolve false quando o evento não tem efeito no estado atual e deve ser descartado.
     */
    public boolean receber(EventoSaga evento, String pagamentoId, Instant agora, PrazosSaga prazos) {
        if (evento == EventoSaga.PAGAMENTO_CONFIRMADO) {
            return receberPagamento(pagamentoId, agora, prazos);
        }
        return switch (estado) {
            case DIAGNOSTICO -> switch (evento) {
                case DIAGNOSTICO_INICIADO -> true;
                case DIAGNOSTICO_CONCLUIDO -> avancar(EstadoSaga.RESERVANDO_INSUMOS, agora, prazos);
                default -> false;
            };
            case RESERVANDO_INSUMOS -> switch (evento) {
                case INSUMOS_RESERVADOS -> avancar(EstadoSaga.GERANDO_ORCAMENTO, agora, prazos);
                case INSUMOS_INSUFICIENTES ->
                        compensar(EstadoSaga.CANCELANDO_EXECUCAO, MotivoCancelamento.INSUMO_INSUFICIENTE, agora, prazos);
                default -> false;
            };
            case GERANDO_ORCAMENTO -> switch (evento) {
                case ORCAMENTO_ENVIADO -> avancar(EstadoSaga.AGUARDANDO_PAGAMENTO, agora, prazos);
                case ORCAMENTO_FALHOU ->
                        compensar(EstadoSaga.CANCELANDO_EXECUCAO, MotivoCancelamento.FALHA_COBRANCA, agora, prazos);
                default -> false;
            };
            case AGUARDANDO_PAGAMENTO -> evento == EventoSaga.PAGAMENTO_RECUSADO
                    && compensar(EstadoSaga.CANCELANDO_COBRANCA, MotivoCancelamento.PAGAMENTO_RECUSADO, agora, prazos);
            case REPARO -> switch (evento) {
                case REPARO_CONCLUIDO -> avancar(EstadoSaga.CONCLUIDA, agora, prazos);
                case REPARO_FALHOU ->
                        compensar(EstadoSaga.ESTORNANDO, MotivoCancelamento.FALHA_REPARO, agora, prazos);
                default -> false;
            };
            case CANCELANDO_COBRANCA -> evento == EventoSaga.COBRANCA_CANCELADA
                    && avancar(EstadoSaga.CANCELANDO_EXECUCAO, agora, prazos);
            case ESTORNANDO -> switch (evento) {
                case PAGAMENTO_ESTORNADO -> registrarEstorno(pagamentoId, agora, prazos);
                case ESTORNO_FALHOU -> avancar(EstadoSaga.FALHA_COMPENSACAO, agora, prazos);
                default -> false;
            };
            case CANCELANDO_EXECUCAO -> evento == EventoSaga.EXECUCAO_CANCELADA
                    && avancar(EstadoSaga.COMPENSADA, agora, prazos);
            case CONCLUIDA, COMPENSADA, FALHA_COMPENSACAO -> false;
        };
    }

    public boolean recusarOrcamento(Instant agora, PrazosSaga prazos) {
        return estado == EstadoSaga.AGUARDANDO_PAGAMENTO
                && compensar(EstadoSaga.CANCELANDO_COBRANCA, MotivoCancelamento.ORCAMENTO_RECUSADO, agora, prazos);
    }

    /**
     * Devolve false quando o prazo ainda não venceu. Se devolver true, o comando do estado resultante deve ser enviado:
     * é um reenvio quando o estado não mudou.
     */
    public boolean vencerPrazo(Instant agora, PrazosSaga prazos) {
        if (prazo == null || prazo.isAfter(agora)) {
            return false;
        }
        if (estado == EstadoSaga.AGUARDANDO_PAGAMENTO) {
            return compensar(EstadoSaga.CANCELANDO_COBRANCA, MotivoCancelamento.PAGAMENTO_EXPIRADO, agora, prazos);
        }
        if (reenvios < prazos.maxReenvios()) {
            reenvios++;
            prazo = agora.plus(prazos.etapa());
            return true;
        }
        return switch (estado) {
            case RESERVANDO_INSUMOS ->
                    compensar(EstadoSaga.CANCELANDO_EXECUCAO, MotivoCancelamento.INSUMO_INSUFICIENTE, agora, prazos);
            case GERANDO_ORCAMENTO ->
                    compensar(EstadoSaga.CANCELANDO_COBRANCA, MotivoCancelamento.FALHA_COBRANCA, agora, prazos);
            default -> avancar(EstadoSaga.FALHA_COMPENSACAO, agora, prazos);
        };
    }

    public Duration duracao() {
        return Duration.between(iniciadaEm, encerradaEm);
    }

    private boolean receberPagamento(String pagamentoId, Instant agora, PrazosSaga prazos) {
        if (pagamentoId != null && pagamentoId.equals(pagamentoEstornadoId)) {
            return false;
        }
        return switch (estado) {
            case AGUARDANDO_PAGAMENTO -> avancar(EstadoSaga.REPARO, agora, prazos);
            case CANCELANDO_COBRANCA -> {
                if (motivo != MotivoCancelamento.PAGAMENTO_EXPIRADO) {
                    yield avancar(EstadoSaga.ESTORNANDO, agora, prazos);
                }
                motivo = null;
                yield avancar(EstadoSaga.REPARO, agora, prazos);
            }
            case CANCELANDO_EXECUCAO, COMPENSADA, FALHA_COMPENSACAO ->
                    avancar(EstadoSaga.ESTORNANDO, agora, prazos);
            default -> false;
        };
    }

    private boolean registrarEstorno(String pagamentoId, Instant agora, PrazosSaga prazos) {
        pagamentoEstornadoId = pagamentoId;
        return avancar(encerradaEm == null ? EstadoSaga.CANCELANDO_EXECUCAO : EstadoSaga.COMPENSADA, agora, prazos);
    }

    private boolean compensar(EstadoSaga destino, MotivoCancelamento motivoCancelamento, Instant agora, PrazosSaga prazos) {
        motivo = motivoCancelamento;
        return avancar(destino, agora, prazos);
    }

    private boolean avancar(EstadoSaga destino, Instant agora, PrazosSaga prazos) {
        estado = destino;
        reenvios = 0;
        if (destino == EstadoSaga.GERANDO_ORCAMENTO) {
            pagamentoExpiraEm = agora.plus(prazos.pagamento()).truncatedTo(ChronoUnit.SECONDS);
        }
        if (destino == EstadoSaga.AGUARDANDO_PAGAMENTO) {
            prazo = pagamentoExpiraEm;
        } else {
            prazo = destino.isAutomatico() ? agora.plus(prazos.etapa()) : null;
        }
        if (encerradaEm == null && (destino == EstadoSaga.CONCLUIDA || destino == EstadoSaga.COMPENSADA)) {
            encerradaEm = agora;
        }
        return true;
    }
}
