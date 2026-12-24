package com.fiap.mecanica.atendimento.adapter.out.client;

import com.fiap.mecanica.atendimento.adapter.out.client.dto.EstoqueIntegracaoDto;
import com.fiap.mecanica.atendimento.adapter.out.client.dto.InsumoIntegracaoDto;
import com.fiap.mecanica.atendimento.application.port.out.EstoqueIntegracaoGateway;
import com.fiap.mecanica.atendimento.exception.InsumoInativoException;
import com.fiap.mecanica.atendimento.exception.InsumoNaoEncontradoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings({"unchecked", "rawtypes"})
class EstoqueIntegracaoAdapterTest {

    private static final String INSUMO_ID = "insumo-1";
    private static final String BASE_URL = "http://estoque-service";
    private static final String AUTHORIZATION_HEADER = "Bearer token-interno";
    private static final String NOME_INSUMO = "Filtro de oleo";
    private static final BigDecimal PRECO_UNITARIO = BigDecimal.valueOf(45);

    @Mock
    private InternalServiceTokenProvider internalServiceTokenProvider;

    @Mock
    private RestClient restClient;

    @Mock
    private RestClient.RequestHeadersUriSpec requestHeadersUriSpec;

    @Mock
    private RestClient.RequestHeadersSpec requestHeadersSpec;

    @Mock
    private RestClient.ResponseSpec responseSpec;

    @Mock
    private RestClient.Builder restClientBuilder;

    private EstoqueIntegracaoAdapter estoqueIntegracaoAdapter;

    @BeforeEach
    void configurarAdapter() {
        when(restClientBuilder.baseUrl(BASE_URL)).thenReturn(restClientBuilder);
        when(restClientBuilder.build()).thenReturn(restClient);
        estoqueIntegracaoAdapter = new EstoqueIntegracaoAdapter(
                BASE_URL, internalServiceTokenProvider, restClientBuilder);
    }


    // ===================== buscarInsumo =====================

    @Test
    void deveRetornarInsumoIntegracaoQuandoBuscarComSucesso() {
        EstoqueIntegracaoDto dto = new EstoqueIntegracaoDto(
                new InsumoIntegracaoDto(INSUMO_ID, NOME_INSUMO, PRECO_UNITARIO), 10L);
        when(internalServiceTokenProvider.obterAuthorizationHeader()).thenReturn(AUTHORIZATION_HEADER);
        when(restClient.get()).thenReturn(requestHeadersUriSpec);
        when(requestHeadersUriSpec.uri("/estoque/{insumoId}", INSUMO_ID)).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_HEADER)).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(EstoqueIntegracaoDto.class)).thenReturn(dto);

        EstoqueIntegracaoGateway.InsumoIntegracao resultado = estoqueIntegracaoAdapter.buscarInsumo(INSUMO_ID);

        assertThat(resultado.id()).isEqualTo(INSUMO_ID);
        assertThat(resultado.nome()).isEqualTo(NOME_INSUMO);
        assertThat(resultado.precoUnitario()).isEqualTo(PRECO_UNITARIO);
    }

    @Test
    void deveLancarInsumoNaoEncontradoExceptionQuandoInsumoNaoExistir() {
        when(internalServiceTokenProvider.obterAuthorizationHeader()).thenReturn(AUTHORIZATION_HEADER);
        when(restClient.get()).thenReturn(requestHeadersUriSpec);
        when(requestHeadersUriSpec.uri("/estoque/{insumoId}", INSUMO_ID)).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_HEADER)).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(EstoqueIntegracaoDto.class))
                .thenThrow(criarHttpClientErrorException(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> estoqueIntegracaoAdapter.buscarInsumo(INSUMO_ID))
                .isInstanceOf(InsumoNaoEncontradoException.class)
                .hasMessageContaining(String.valueOf(INSUMO_ID));
    }

    @Test
    void deveLancarInsumoInativoExceptionQuandoCadastroEstiverInativo() {
        when(internalServiceTokenProvider.obterAuthorizationHeader()).thenReturn(AUTHORIZATION_HEADER);
        when(restClient.get()).thenReturn(requestHeadersUriSpec);
        when(requestHeadersUriSpec.uri("/estoque/{insumoId}", INSUMO_ID)).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_HEADER)).thenReturn(requestHeadersSpec);
        when(requestHeadersSpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(EstoqueIntegracaoDto.class))
                .thenThrow(criarHttpClientErrorException(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> estoqueIntegracaoAdapter.buscarInsumo(INSUMO_ID))
                .isInstanceOf(InsumoInativoException.class)
                .hasMessageContaining(String.valueOf(INSUMO_ID));
    }

    private HttpClientErrorException criarHttpClientErrorException(HttpStatus status) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), HttpHeaders.EMPTY, new byte[0], null);
    }
}
