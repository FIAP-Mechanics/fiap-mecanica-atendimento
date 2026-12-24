package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.OutboxJpaEntity;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface OutboxSpringDataRepository extends JpaRepository<OutboxJpaEntity, Long> {

    List<OutboxJpaEntity> findByPublicadaEmIsNullOrderBySequencia(Limit limite);

    @Query(value = "select pg_try_advisory_xact_lock(:chave)", nativeQuery = true)
    boolean obterExclusividade(long chave);
}
