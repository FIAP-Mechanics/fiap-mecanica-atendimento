package com.fiap.mecanica.atendimento.infrastructure.configuration;

import com.fiap.mecanica.atendimento.application.port.in.AtendimentoUseCase;
import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import com.fiap.mecanica.atendimento.application.port.in.TemplateUseCase;
import com.fiap.mecanica.atendimento.application.port.out.AtendimentoMetricasGateway;
import com.fiap.mecanica.atendimento.application.port.out.ClienteIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.ComandoGateway;
import com.fiap.mecanica.atendimento.application.port.out.EstoqueIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.MensagemProcessadaGateway;
import com.fiap.mecanica.atendimento.application.port.out.NotificationGateway;
import com.fiap.mecanica.atendimento.application.port.out.OrdemServicoGateway;
import com.fiap.mecanica.atendimento.application.port.out.SagaGateway;
import com.fiap.mecanica.atendimento.application.port.out.ServicoIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.TemplateGateway;
import com.fiap.mecanica.atendimento.application.port.out.TransacaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.VeiculoIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.usecase.AtendimentoInteractor;
import com.fiap.mecanica.atendimento.application.usecase.SagaInteractor;
import com.fiap.mecanica.atendimento.application.usecase.TemplateInteractor;
import com.fiap.mecanica.atendimento.domain.saga.PrazosSaga;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ApplicationConfiguration {

    @Bean
    public AtendimentoUseCase atendimentoUseCase(OrdemServicoGateway ordemServicoGateway,
                                                 ClienteIntegracaoGateway clienteIntegracaoGateway,
                                                 VeiculoIntegracaoGateway veiculoIntegracaoGateway,
                                                 ServicoIntegracaoGateway servicoIntegracaoGateway,
                                                 EstoqueIntegracaoGateway estoqueIntegracaoGateway,
                                                 SagaGateway sagaGateway,
                                                 ComandoGateway comandoGateway,
                                                 TransacaoGateway transacaoGateway,
                                                 NotificationGateway notificationGateway,
                                                 AtendimentoMetricasGateway metricasGateway) {
        return new AtendimentoInteractor(ordemServicoGateway, clienteIntegracaoGateway, veiculoIntegracaoGateway,
                servicoIntegracaoGateway, estoqueIntegracaoGateway, sagaGateway, comandoGateway, transacaoGateway,
                notificationGateway, metricasGateway);
    }

    @Bean
    public SagaUseCase sagaUseCase(SagaGateway sagaGateway,
                                   OrdemServicoGateway ordemServicoGateway,
                                   MensagemProcessadaGateway mensagemProcessadaGateway,
                                   ComandoGateway comandoGateway,
                                   TransacaoGateway transacaoGateway,
                                   NotificationGateway notificationGateway,
                                   AtendimentoMetricasGateway metricasGateway,
                                   PrazosSaga prazosSaga) {
        return new SagaInteractor(sagaGateway, ordemServicoGateway, mensagemProcessadaGateway, comandoGateway,
                transacaoGateway, notificationGateway, metricasGateway, prazosSaga);
    }

    @Bean
    public PrazosSaga prazosSaga(@Value("${saga.prazo-pagamento}") Duration pagamento,
                                 @Value("${saga.prazo-etapa}") Duration etapa,
                                 @Value("${saga.max-reenvios}") int maxReenvios) {
        return new PrazosSaga(pagamento, etapa, maxReenvios);
    }

    @Bean
    public TemplateUseCase templateUseCase(TemplateGateway templateGateway) {
        return new TemplateInteractor(templateGateway);
    }
}
