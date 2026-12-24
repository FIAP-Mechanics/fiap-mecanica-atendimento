package com.fiap.mecanica.atendimento.application.port.out;

import com.fiap.mecanica.atendimento.domain.saga.Saga;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SagaGateway {

    void salvar(Saga saga);

    /**
     * Trava a saga até o fim da transação, para que eventos simultâneos da mesma OS sejam processados um de cada vez.
     */
    Optional<Saga> buscarComTrava(String osId);

    List<String> buscarComPrazoVencido(Instant agora);
}
