package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.mapper;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.SagaJpaEntity;
import com.fiap.mecanica.atendimento.domain.saga.Saga;

public class SagaJpaMapper {

    private SagaJpaMapper() {
    }

    public static Saga toDomain(SagaJpaEntity entity) {
        return Saga.builder()
                .osId(entity.getOsId())
                .estado(entity.getEstado())
                .motivo(entity.getMotivo())
                .prazo(entity.getPrazo())
                .reenvios(entity.getReenvios())
                .pagamentoExpiraEm(entity.getPagamentoExpiraEm())
                .pagamentoEstornadoId(entity.getPagamentoEstornadoId())
                .iniciadaEm(entity.getIniciadaEm())
                .encerradaEm(entity.getEncerradaEm())
                .build();
    }

    public static SagaJpaEntity toJpaEntity(Saga saga) {
        return SagaJpaEntity.builder()
                .osId(saga.getOsId())
                .estado(saga.getEstado())
                .motivo(saga.getMotivo())
                .prazo(saga.getPrazo())
                .reenvios(saga.getReenvios())
                .pagamentoExpiraEm(saga.getPagamentoExpiraEm())
                .pagamentoEstornadoId(saga.getPagamentoEstornadoId())
                .iniciadaEm(saga.getIniciadaEm())
                .encerradaEm(saga.getEncerradaEm())
                .build();
    }
}
