package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "outbox", indexes = @Index(name = "idx_outbox_pendentes", columnList = "publicada_em, sequencia"))
public class OutboxJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long sequencia;

    @Column(name = "mensagem_id", nullable = false, unique = true)
    private String mensagemId;

    @Column(nullable = false)
    private String tipo;

    @Column(name = "os_id", nullable = false)
    private String osId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String conteudo;

    private String traceparent;

    @Column(name = "request_id")
    private String requestId;

    @Column(name = "criada_em", nullable = false)
    private Instant criadaEm;

    @Setter
    @Column(name = "publicada_em")
    private Instant publicadaEm;
}
