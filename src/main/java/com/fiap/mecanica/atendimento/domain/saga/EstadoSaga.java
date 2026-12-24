package com.fiap.mecanica.atendimento.domain.saga;

import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum EstadoSaga {
    DIAGNOSTICO(ComandoSaga.ABRIR_EXECUCAO, false),
    RESERVANDO_INSUMOS(ComandoSaga.RESERVAR_INSUMOS, true),
    GERANDO_ORCAMENTO(ComandoSaga.GERAR_ORCAMENTO, true),
    AGUARDANDO_PAGAMENTO(null, false),
    REPARO(ComandoSaga.LIBERAR_REPARO, false),
    CONCLUIDA(null, false),
    CANCELANDO_COBRANCA(ComandoSaga.CANCELAR_COBRANCA, true),
    ESTORNANDO(ComandoSaga.ESTORNAR_PAGAMENTO, true),
    CANCELANDO_EXECUCAO(ComandoSaga.CANCELAR_EXECUCAO, true),
    COMPENSADA(null, false),
    FALHA_COMPENSACAO(null, false);

    private final ComandoSaga comando;

    private final boolean automatico;
}
