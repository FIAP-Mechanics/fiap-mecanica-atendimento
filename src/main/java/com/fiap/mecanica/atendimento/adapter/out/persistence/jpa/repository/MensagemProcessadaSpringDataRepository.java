package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.MensagemProcessadaJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MensagemProcessadaSpringDataRepository extends JpaRepository<MensagemProcessadaJpaEntity, String> {
}
