package com.fiap.mecanica.atendimento.adapter.in.messaging;

import com.fiap.mecanica.atendimento.adapter.in.web.filter.RequestIdFilter;
import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand;
import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import com.fiap.mecanica.atendimento.domain.saga.EventoSaga;
import lombok.AllArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;

@AllArgsConstructor
@Component
public class EventosListener {

    public static final String FILA_EVENTOS = "atendimento.eventos";

    private static final Logger LOGGER = LoggerFactory.getLogger(EventosListener.class);
    private static final String MDC_OS_ID = "osId";

    private final SagaUseCase sagaUseCase;
    private final JsonMapper jsonMapper;

    @RabbitListener(queues = FILA_EVENTOS)
    public void receber(Message mensagem) {
        Object requestId = mensagem.getMessageProperties().getHeader(RequestIdFilter.HEADER);
        MDC.put(RequestIdFilter.MDC_KEY, requestId != null ? requestId.toString() : UUID.randomUUID().toString());
        try {
            processar(ler(mensagem));
        } finally {
            MDC.remove(RequestIdFilter.MDC_KEY);
            MDC.remove(MDC_OS_ID);
        }
    }

    private void processar(EnvelopeEvento envelope) {
        MDC.put(MDC_OS_ID, envelope.osId());
        Optional<EventoSaga> tipo = EventoSaga.deTipo(envelope.tipo());
        if (tipo.isEmpty()) {
            LOGGER.warn("Evento de tipo desconhecido descartado. mensagem={}, tipo={}", envelope.id(), envelope.tipo());
            return;
        }
        sagaUseCase.processarEvento(new EventoParticipanteCommand(
                envelope.id(), tipo.get(), envelope.osId(), envelope.dados()));
    }

    private EnvelopeEvento ler(Message mensagem) {
        try {
            EnvelopeEvento envelope = jsonMapper.readValue(mensagem.getBody(), EnvelopeEvento.class);
            if (envelope == null) {
                throw new MensagemInvalidaException("Mensagem vazia.");
            }
            return envelope;
        } catch (JacksonException ex) {
            throw new MensagemInvalidaException("Mensagem ilegível.", ex);
        }
    }
}
