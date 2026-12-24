package com.fiap.mecanica.atendimento.adapter.out.client;

import com.fiap.mecanica.atendimento.adapter.out.client.dto.EstoqueIntegracaoDto;
import com.fiap.mecanica.atendimento.application.port.out.EstoqueIntegracaoGateway;
import com.fiap.mecanica.atendimento.exception.InsumoInativoException;
import com.fiap.mecanica.atendimento.exception.InsumoNaoEncontradoException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;


@Component
public class EstoqueIntegracaoAdapter implements EstoqueIntegracaoGateway {

    private final RestClient restClient;
    private final InternalServiceTokenProvider internalServiceTokenProvider;

    public EstoqueIntegracaoAdapter(
            @Value("${clients.execucao-service.base-url}") String baseUrl,
            InternalServiceTokenProvider internalServiceTokenProvider,
            RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.internalServiceTokenProvider = internalServiceTokenProvider;
    }

    @Override
    public InsumoIntegracao buscarInsumo(String insumoId) {
        try {
            EstoqueIntegracaoDto dto = restClient.get()
                    .uri("/estoque/{insumoId}", insumoId)
                    .header(HttpHeaders.AUTHORIZATION, internalServiceTokenProvider.obterAuthorizationHeader())
                    .retrieve()
                    .body(EstoqueIntegracaoDto.class);
            return new InsumoIntegracao(dto.insumo().id(), dto.insumo().nome(), dto.insumo().precoUnitario());
        } catch (HttpClientErrorException.NotFound ex) {
            throw new InsumoNaoEncontradoException(insumoId);
        } catch (HttpClientErrorException.BadRequest ex) {
            throw new InsumoInativoException(insumoId);
        }
    }

}
