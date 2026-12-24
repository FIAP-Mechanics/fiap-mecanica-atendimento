package com.fiap.mecanica.atendimento.application.port.out;

import java.math.BigDecimal;

public interface EstoqueIntegracaoGateway {

    InsumoIntegracao buscarInsumo(String insumoId);

    record InsumoIntegracao(String id, String nome, BigDecimal precoUnitario) {
    }
}
