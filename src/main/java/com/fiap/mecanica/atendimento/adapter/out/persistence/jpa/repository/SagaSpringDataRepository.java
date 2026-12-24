package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.SagaJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SagaSpringDataRepository extends JpaRepository<SagaJpaEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SagaJpaEntity s where s.osId = :osId")
    Optional<SagaJpaEntity> buscarComTrava(String osId);

    @Query("select s.osId from SagaJpaEntity s where s.prazo <= :agora order by s.prazo")
    List<String> buscarComPrazoVencido(Instant agora, Limit limite);
}
