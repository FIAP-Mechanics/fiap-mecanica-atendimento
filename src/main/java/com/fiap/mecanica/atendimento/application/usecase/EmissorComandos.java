package com.fiap.mecanica.atendimento.application.usecase;

import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand.ItemInsumo;
import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand.ItemServico;
import com.fiap.mecanica.atendimento.application.port.out.ComandoGateway;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import com.fiap.mecanica.atendimento.domain.saga.ComandoSaga;
import com.fiap.mecanica.atendimento.domain.saga.Saga;

import java.util.List;
import java.util.Map;

class EmissorComandos {

    private final ComandoGateway comandoGateway;

    EmissorComandos(ComandoGateway comandoGateway) {
        this.comandoGateway = comandoGateway;
    }

    void emitirComandoDoEstado(Saga saga, OrdemServico ordemServico) {
        ComandoSaga comando = saga.getEstado().getComando();
        if (comando != null) {
            comandoGateway.registrar(comando, saga.getOsId(), dados(comando, saga, ordemServico));
        }
    }

    private Map<String, Object> dados(ComandoSaga comando, Saga saga, OrdemServico ordemServico) {
        return switch (comando) {
            case ABRIR_EXECUCAO -> Map.of(
                    "veiculoId", ordemServico.getVeiculoId(),
                    "relatoCliente", ordemServico.getRelatoCliente(),
                    "servicos", servicos(ordemServico),
                    "insumos", insumos(ordemServico));
            case GERAR_ORCAMENTO -> Map.of(
                    "cliente", Map.of(
                            "id", ordemServico.getClienteId(),
                            "nome", ordemServico.getClienteNome(),
                            "email", ordemServico.getClienteEmail()),
                    "servicos", servicos(ordemServico),
                    "insumos", insumos(ordemServico),
                    "expiraEm", saga.getPagamentoExpiraEm());
            case RESERVAR_INSUMOS, LIBERAR_REPARO -> Map.of();
            case CANCELAR_COBRANCA, ESTORNAR_PAGAMENTO, CANCELAR_EXECUCAO -> Map.of("motivo", saga.getMotivo().name());
        };
    }

    private List<ItemServico> servicos(OrdemServico ordemServico) {
        return ordemServico.getOrcamento().getServicos().stream()
                .map(item -> new ItemServico(item.getServicoId(), item.getNomeServico(), item.getValorUnitario(), item.getQuantidade()))
                .toList();
    }

    private List<ItemInsumo> insumos(OrdemServico ordemServico) {
        return ordemServico.getOrcamento().getInsumos().stream()
                .map(item -> new ItemInsumo(item.getInsumoId(), item.getNomeInsumo(), item.getPrecoUnitario(), item.getQuantidade()))
                .toList();
    }
}
