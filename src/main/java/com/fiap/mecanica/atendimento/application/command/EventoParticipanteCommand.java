package com.fiap.mecanica.atendimento.application.command;

import com.fiap.mecanica.atendimento.domain.saga.EventoSaga;

import java.math.BigDecimal;
import java.util.List;

public record EventoParticipanteCommand(String id, EventoSaga tipo, String osId, Dados dados) {

    public record Dados(
            String observacoes,
            List<ItemServico> servicos,
            List<ItemInsumo> insumos,
            List<InsumoFaltante> faltantes,
            BigDecimal valorTotal,
            String linkPagamento,
            String pagamentoId,
            String motivo
    ) {
        public Dados {
            servicos = servicos == null ? List.of() : servicos;
            insumos = insumos == null ? List.of() : insumos;
            faltantes = faltantes == null ? List.of() : faltantes;
        }
    }

    public record ItemServico(Long servicoId, String nome, BigDecimal valorUnitario, Integer quantidade) {
    }

    public record ItemInsumo(String insumoId, String nome, BigDecimal precoUnitario, Integer quantidade) {
    }

    public record InsumoFaltante(String insumoId, String nome, Integer solicitado, Integer disponivel) {
    }
}
