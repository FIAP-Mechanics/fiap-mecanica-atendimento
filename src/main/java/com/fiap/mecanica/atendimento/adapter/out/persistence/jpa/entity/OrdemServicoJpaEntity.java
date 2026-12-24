package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity;

import com.fiap.mecanica.atendimento.domain.MotivoCancelamento;
import com.fiap.mecanica.atendimento.domain.Status;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ordem_servico")
public class OrdemServicoJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Enumerated(EnumType.STRING)
    private Status status;

    @Column(name = "cliente_id")
    private Long clienteId;

    @Column(name = "cliente_nome")
    private String clienteNome;

    @Column(name = "cliente_email")
    private String clienteEmail;

    @Column(name = "veiculo_id")
    private Long veiculoId;

    @Column(columnDefinition = "TEXT")
    private String relatoCliente;

    @Column(columnDefinition = "TEXT")
    private String observacoesDiagnostico;

    @Enumerated(EnumType.STRING)
    @Column(name = "motivo_cancelamento")
    private MotivoCancelamento motivoCancelamento;

    @Column(name = "link_pagamento", columnDefinition = "TEXT")
    private String linkPagamento;

    @Column(name = "data_criacao")
    private LocalDateTime dataCriacao;

    @ElementCollection
    @CollectionTable(name = "ordem_servico_historico", joinColumns = @JoinColumn(name = "ordem_servico_id"))
    @Builder.Default
    private List<TrocaStatusJpaEmbeddable> historicoDeEventos = new ArrayList<>();

    @OneToOne(mappedBy = "ordemServico", cascade = CascadeType.ALL, orphanRemoval = true)
    @ToString.Exclude
    private OrcamentoJpaEntity orcamento;
}
