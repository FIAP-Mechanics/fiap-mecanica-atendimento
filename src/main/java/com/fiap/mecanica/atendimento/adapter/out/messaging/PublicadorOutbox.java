package com.fiap.mecanica.atendimento.adapter.out.messaging;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.OutboxJpaEntity;
import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository.OutboxSpringDataRepository;
import lombok.AllArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@AllArgsConstructor
@Component
public class PublicadorOutbox {

    public static final String EXCHANGE_COMANDOS = "mecanica.comandos";

    private static final Logger LOGGER = LoggerFactory.getLogger(PublicadorOutbox.class);
    private static final long CHAVE_EXCLUSIVIDADE = 860_001L;
    private static final long ESPERA_CONFIRMACAO_SEGUNDOS = 5;
    // shortcut: com 100 ou mais mensagens sem destino as demais esperam; paginar se um participante ficar dias sem fila
    private static final Limit LOTE = Limit.of(100);

    private final OutboxSpringDataRepository repository;
    private final RabbitTemplate rabbitTemplate;

    @Scheduled(fixedDelayString = "${outbox.intervalo}")
    @Transactional
    public void publicarPendentes() {
        if (!repository.obterExclusividade(CHAVE_EXCLUSIVIDADE)) {
            return;
        }
        Set<String> ordensBloqueadas = new HashSet<>();
        for (OutboxJpaEntity pendente : repository.findByPublicadaEmIsNullOrderBySequencia(LOTE)) {
            if (ordensBloqueadas.contains(pendente.getOsId())) {
                continue;
            }
            try {
                if (publicar(pendente)) {
                    pendente.setPublicadaEm(Instant.now());
                } else {
                    ordensBloqueadas.add(pendente.getOsId());
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (AmqpException | ExecutionException | TimeoutException ex) {
                LOGGER.warn("Broker indisponível; as mensagens pendentes serão publicadas depois. causa={}", ex.toString());
                return;
            }
        }
    }

    private boolean publicar(OutboxJpaEntity pendente) throws InterruptedException, ExecutionException, TimeoutException {
        CorrelationData correlacao = new CorrelationData(pendente.getMensagemId());
        rabbitTemplate.send(EXCHANGE_COMANDOS, pendente.getTipo(), montar(pendente), correlacao);
        boolean confirmada = correlacao.getFuture().get(ESPERA_CONFIRMACAO_SEGUNDOS, TimeUnit.SECONDS).ack();
        if (confirmada && correlacao.getReturned() == null) {
            LOGGER.info("Comando publicado. mensagem={}, tipo={}, osId={}",
                    pendente.getMensagemId(), pendente.getTipo(), pendente.getOsId());
            return true;
        }
        LOGGER.warn("Comando não entregue a nenhuma fila; nova tentativa depois. mensagem={}, tipo={}, osId={}",
                pendente.getMensagemId(), pendente.getTipo(), pendente.getOsId());
        return false;
    }

    private Message montar(OutboxJpaEntity pendente) {
        Message mensagem = MessageBuilder.withBody(pendente.getConteudo().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setMessageId(pendente.getMensagemId())
                .build();
        if (pendente.getTraceparent() != null) {
            mensagem.getMessageProperties().setHeader("traceparent", pendente.getTraceparent());
        }
        if (pendente.getRequestId() != null) {
            mensagem.getMessageProperties().setHeader("X-Request-ID", pendente.getRequestId());
        }
        return mensagem;
    }
}
