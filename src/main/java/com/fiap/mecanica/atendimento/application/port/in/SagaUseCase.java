package com.fiap.mecanica.atendimento.application.port.in;

import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand;
import com.fiap.mecanica.atendimento.domain.OrdemServico;

public interface SagaUseCase {

    void processarEvento(EventoParticipanteCommand evento);

    OrdemServico recusarOrcamento(String osId);

    void verificarPrazos();
}
