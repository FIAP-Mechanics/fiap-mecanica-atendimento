package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.gateway;

import com.fiap.mecanica.atendimento.application.port.out.TransacaoGateway;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Supplier;

@Component
public class TransacaoSpringGateway implements TransacaoGateway {

    @Override
    @Transactional
    public <T> T executar(Supplier<T> operacao) {
        return operacao.get();
    }
}
