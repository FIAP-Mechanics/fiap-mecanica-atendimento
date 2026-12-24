package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "mensagem_processada")
public class MensagemProcessadaJpaEntity {

    @Id
    private String id;

    @Column(nullable = false)
    private String tipo;

    @Column(name = "os_id", nullable = false)
    private String osId;

    @Column(name = "processada_em", nullable = false)
    private Instant processadaEm;
}
