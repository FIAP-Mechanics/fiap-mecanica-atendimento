package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity;

import com.fiap.mecanica.atendimento.domain.MotivoCancelamento;
import com.fiap.mecanica.atendimento.domain.saga.EstadoSaga;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "saga", indexes = @Index(name = "idx_saga_prazo", columnList = "prazo"))
public class SagaJpaEntity {

    @Id
    @Column(name = "os_id")
    private String osId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EstadoSaga estado;

    @Enumerated(EnumType.STRING)
    private MotivoCancelamento motivo;

    private Instant prazo;

    @Column(nullable = false)
    private int reenvios;

    @Column(name = "pagamento_expira_em")
    private Instant pagamentoExpiraEm;

    @Column(name = "pagamento_estornado_id")
    private String pagamentoEstornadoId;

    @Column(name = "iniciada_em", nullable = false)
    private Instant iniciadaEm;

    @Column(name = "encerrada_em")
    private Instant encerradaEm;
}
