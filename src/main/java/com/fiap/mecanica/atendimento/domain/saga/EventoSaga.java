package com.fiap.mecanica.atendimento.domain.saga;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.Optional;

@AllArgsConstructor
@Getter
public enum EventoSaga {
    DIAGNOSTICO_INICIADO("execucao.diagnostico-iniciado"),
    DIAGNOSTICO_CONCLUIDO("execucao.diagnostico-concluido"),
    INSUMOS_RESERVADOS("execucao.insumos-reservados"),
    INSUMOS_INSUFICIENTES("execucao.insumos-insuficientes"),
    REPARO_CONCLUIDO("execucao.reparo-concluido"),
    REPARO_FALHOU("execucao.reparo-falhou"),
    EXECUCAO_CANCELADA("execucao.cancelada"),
    ORCAMENTO_ENVIADO("pagamento.orcamento-enviado"),
    ORCAMENTO_FALHOU("pagamento.orcamento-falhou"),
    PAGAMENTO_CONFIRMADO("pagamento.pagamento-confirmado"),
    PAGAMENTO_RECUSADO("pagamento.pagamento-recusado"),
    COBRANCA_CANCELADA("pagamento.cobranca-cancelada"),
    PAGAMENTO_ESTORNADO("pagamento.pagamento-estornado"),
    ESTORNO_FALHOU("pagamento.estorno-falhou");

    private final String tipo;

    public static Optional<EventoSaga> deTipo(String tipo) {
        return Arrays.stream(values()).filter(evento -> evento.tipo.equals(tipo)).findFirst();
    }
}
