package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.gateway;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.entity.MensagemProcessadaJpaEntity;
import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository.MensagemProcessadaSpringDataRepository;
import com.fiap.mecanica.atendimento.application.port.out.MensagemProcessadaGateway;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@AllArgsConstructor
@Component
@Transactional
public class MensagemProcessadaJpaGateway implements MensagemProcessadaGateway {

    private final MensagemProcessadaSpringDataRepository repository;

    @Override
    public boolean foiProcessada(String mensagemId) {
        return repository.existsById(mensagemId);
    }

    @Override
    public void registrar(String mensagemId, String tipo, String osId) {
        repository.save(new MensagemProcessadaJpaEntity(mensagemId, tipo, osId, Instant.now()));
    }
}
