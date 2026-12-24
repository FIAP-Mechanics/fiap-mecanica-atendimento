package com.fiap.mecanica.atendimento.application.port.out;

import com.fiap.mecanica.atendimento.domain.saga.ComandoSaga;

import java.util.Map;

public interface ComandoGateway {

    void registrar(ComandoSaga comando, String osId, Map<String, Object> dados);
}
