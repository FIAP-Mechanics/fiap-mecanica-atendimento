package com.fiap.mecanica.atendimento.application.usecase;

import com.fiap.mecanica.atendimento.application.port.out.AtendimentoMetricasGateway;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import com.fiap.mecanica.atendimento.domain.Status;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

record MudancaStatus(Status anterior, Status novo, Duration permanencia) {

    static Optional<MudancaStatus> aplicar(OrdemServico ordemServico, Status novo) {
        Status anterior = ordemServico.getStatus();
        if (anterior == novo) {
            return Optional.empty();
        }
        Duration permanencia = ordemServico.tempoNoStatusAtual(LocalDateTime.now());
        ordemServico.atualizarStatus(novo);
        return Optional.of(new MudancaStatus(anterior, novo, permanencia));
    }

    void registrar(AtendimentoMetricasGateway metricasGateway) {
        metricasGateway.registrarTransicao(anterior, novo, permanencia);
    }
}
