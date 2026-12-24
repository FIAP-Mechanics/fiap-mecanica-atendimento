package com.fiap.mecanica.atendimento.adapter.out.messaging;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.OutboxJpaEntity;
import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository.OutboxSpringDataRepository;
import com.fiap.mecanica.atendimento.application.port.out.ComandoGateway;
import com.fiap.mecanica.atendimento.domain.saga.ComandoSaga;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import lombok.AllArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@AllArgsConstructor
@Component
public class OutboxComandoGateway implements ComandoGateway {

    private static final int VERSAO = 1;
    private static final String MDC_REQUEST_ID = "request_id";

    private final OutboxSpringDataRepository repository;
    private final JsonMapper jsonMapper;
    private final Tracer tracer;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(ComandoSaga comando, String osId, Map<String, Object> dados) {
        String id = UUID.randomUUID().toString();
        Instant agora = Instant.now();
        repository.save(OutboxJpaEntity.builder()
                .mensagemId(id)
                .tipo(comando.getTipo())
                .osId(osId)
                .conteudo(jsonMapper.writeValueAsString(new Envelope(id, comando.getTipo(), VERSAO, osId, agora, dados)))
                .traceparent(traceparentAtual())
                .requestId(MDC.get(MDC_REQUEST_ID))
                .criadaEm(agora)
                .build());
    }

    private String traceparentAtual() {
        Span span = tracer.currentSpan();
        if (span == null) {
            return null;
        }
        TraceContext contexto = span.context();
        return "00-%s-%s-%s".formatted(contexto.traceId(), contexto.spanId(),
                Boolean.TRUE.equals(contexto.sampled()) ? "01" : "00");
    }

    private record Envelope(String id, String tipo, int versao, String osId, Instant ocorridoEm, Map<String, Object> dados) {
    }
}
