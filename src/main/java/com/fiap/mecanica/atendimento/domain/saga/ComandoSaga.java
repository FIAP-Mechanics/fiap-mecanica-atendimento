package com.fiap.mecanica.atendimento.domain.saga;

import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum ComandoSaga {
    ABRIR_EXECUCAO("execucao.abrir"),
    RESERVAR_INSUMOS("execucao.reservar-insumos"),
    LIBERAR_REPARO("execucao.liberar-reparo"),
    CANCELAR_EXECUCAO("execucao.cancelar"),
    GERAR_ORCAMENTO("pagamento.gerar-orcamento"),
    CANCELAR_COBRANCA("pagamento.cancelar-cobranca"),
    ESTORNAR_PAGAMENTO("pagamento.estornar-pagamento");

    private final String tipo;
}
