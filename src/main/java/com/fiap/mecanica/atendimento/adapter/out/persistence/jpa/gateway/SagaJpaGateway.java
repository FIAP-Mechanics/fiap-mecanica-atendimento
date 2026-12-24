package com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.gateway;

import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.mapper.SagaJpaMapper;
import com.fiap.mecanica.atendimento.adapter.out.persistence.jpa.repository.SagaSpringDataRepository;
import com.fiap.mecanica.atendimento.application.port.out.SagaGateway;
import com.fiap.mecanica.atendimento.domain.saga.Saga;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@AllArgsConstructor
@Component
@Transactional
public class SagaJpaGateway implements SagaGateway {

    private static final int VENCIDAS_POR_VERIFICACAO = 100;

    private final SagaSpringDataRepository repository;

    @Override
    public void salvar(Saga saga) {
        repository.save(SagaJpaMapper.toJpaEntity(saga));
    }

    @Override
    public Optional<Saga> buscarComTrava(String osId) {
        return repository.buscarComTrava(osId).map(SagaJpaMapper::toDomain);
    }

    @Override
    public List<String> buscarComPrazoVencido(Instant agora) {
        return repository.buscarComPrazoVencido(agora, Limit.of(VENCIDAS_POR_VERIFICACAO));
    }
}
