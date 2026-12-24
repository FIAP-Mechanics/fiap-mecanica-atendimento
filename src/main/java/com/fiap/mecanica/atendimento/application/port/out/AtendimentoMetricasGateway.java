package com.fiap.mecanica.atendimento.application.port.out;

import com.fiap.mecanica.atendimento.domain.MotivoCancelamento;
import com.fiap.mecanica.atendimento.domain.Status;

import java.time.Duration;

public interface AtendimentoMetricasGateway {

    void registrarOrdemCriada();

    void registrarTransicao(Status statusAnterior, Status novoStatus, Duration permanenciaNoStatusAnterior);

    void registrarFalhaNotificacao();

    void registrarSagaIniciada();

    void registrarSagaConcluida(Duration duracao);

    void registrarSagaCompensada(MotivoCancelamento motivo, Duration duracao);

    void registrarFalhaCompensacao();
}
