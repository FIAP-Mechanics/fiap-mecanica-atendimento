package com.fiap.mecanica.atendimento.application.port.out;

import java.util.function.Supplier;

public interface TransacaoGateway {

    <T> T executar(Supplier<T> operacao);
}
