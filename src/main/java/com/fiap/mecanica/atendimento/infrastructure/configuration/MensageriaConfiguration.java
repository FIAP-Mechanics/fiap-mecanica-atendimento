package com.fiap.mecanica.atendimento.infrastructure.configuration;

import com.fiap.mecanica.atendimento.adapter.in.messaging.EventosListener;
import com.fiap.mecanica.atendimento.adapter.in.messaging.MensagemInvalidaException;
import com.fiap.mecanica.atendimento.adapter.out.messaging.PublicadorOutbox;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.amqp.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MensageriaConfiguration {

    public static final String EXCHANGE_EVENTOS = "mecanica.eventos";
    public static final String FILA_EVENTOS_DLQ = EventosListener.FILA_EVENTOS + ".dlq";

    @Bean
    public TopicExchange exchangeComandos() {
        return new TopicExchange(PublicadorOutbox.EXCHANGE_COMANDOS);
    }

    @Bean
    public TopicExchange exchangeEventos() {
        return new TopicExchange(EXCHANGE_EVENTOS);
    }

    @Bean
    public Queue filaEventos() {
        return QueueBuilder.durable(EventosListener.FILA_EVENTOS)
                .deadLetterExchange("")
                .deadLetterRoutingKey(FILA_EVENTOS_DLQ)
                .build();
    }

    @Bean
    public Queue filaEventosDlq() {
        return QueueBuilder.durable(FILA_EVENTOS_DLQ).build();
    }

    @Bean
    public Binding vinculoEventos(Queue filaEventos, TopicExchange exchangeEventos) {
        return BindingBuilder.bind(filaEventos).to(exchangeEventos).with("#");
    }

    @Bean
    public RabbitListenerRetrySettingsCustomizer mensagemInvalidaSemRepeticao() {
        return settings -> settings.setExceptionPredicate(falha -> !causadaPorMensagemInvalida(falha));
    }

    private boolean causadaPorMensagemInvalida(Throwable falha) {
        for (Throwable causa = falha; causa != null; causa = causa.getCause()) {
            if (causa instanceof MensagemInvalidaException) {
                return true;
            }
        }
        return false;
    }
}
