package com.fiap.mecanica.atendimento.adapter.in.scheduling;

import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import lombok.AllArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@AllArgsConstructor
@Component
public class VerificadorPrazosSaga {

    private final SagaUseCase sagaUseCase;

    @Scheduled(fixedDelayString = "${saga.verificacao-intervalo}")
    public void verificar() {
        sagaUseCase.verificarPrazos();
    }
}
