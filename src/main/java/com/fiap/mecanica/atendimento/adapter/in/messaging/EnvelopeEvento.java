package com.fiap.mecanica.atendimento.adapter.in.messaging;

import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand.Dados;

record EnvelopeEvento(String id, String tipo, Integer versao, String osId, Dados dados) {

    private static final int VERSAO_SUPORTADA = 1;

    EnvelopeEvento {
        if (id == null || tipo == null || osId == null || dados == null) {
            throw new MensagemInvalidaException("Envelope incompleto.");
        }
        if (versao == null || versao != VERSAO_SUPORTADA) {
            throw new MensagemInvalidaException("Versão de mensagem desconhecida: " + versao);
        }
    }
}
