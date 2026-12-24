package com.fiap.mecanica.atendimento.application.port.out;

public interface MensagemProcessadaGateway {

    boolean foiProcessada(String mensagemId);

    void registrar(String mensagemId, String tipo, String osId);
}
