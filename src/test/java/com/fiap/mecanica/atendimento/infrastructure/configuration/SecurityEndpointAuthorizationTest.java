package com.fiap.mecanica.atendimento.infrastructure.configuration;

import com.fiap.mecanica.atendimento.adapter.in.web.controller.AtendimentoController;
import com.fiap.mecanica.atendimento.adapter.in.web.controller.TemplateController;
import com.fiap.mecanica.atendimento.application.port.in.AtendimentoUseCase;
import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import com.fiap.mecanica.atendimento.application.port.in.TemplateUseCase;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import com.fiap.mecanica.atendimento.domain.Status;
import com.fiap.mecanica.atendimento.exception.RecusaIndisponivelException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AtendimentoController.class, TemplateController.class})
@Import({SecurityConfiguration.class, SecurityEndpointAuthorizationTest.MockConfig.class})
@TestPropertySource(properties = "security.jwt.secret=0123456789abcdef0123456789abcdef")
class SecurityEndpointAuthorizationTest {

    private static final String ORDEM_ID = "550e8400-e29b-41d4-a716-446655440000";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AtendimentoUseCase atendimentoUseCase;
    @Autowired
    private SagaUseCase sagaUseCase;
    @Autowired
    private TemplateUseCase templateUseCase;

    @BeforeEach
    void setUp() {
        reset(atendimentoUseCase, sagaUseCase, templateUseCase);
    }

    @Test
    void atendentePodeIniciarAtendimento() throws Exception {
        when(atendimentoUseCase.iniciarAtendimento(eq(1L), eq(2L), eq("Nao liga"), any(), any()))
                .thenReturn(ordem(Status.RECEBIDA));

        mockMvc.perform(post("/atendimento/iniciar")
                        .with(jwt().authorities(() -> "ROLE_ATENDENTE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "cliente": 1,
                                  "veiculo": 2,
                                  "relatoCliente": "Nao liga"
                                }
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void listagemDeAtendimentosAbertosExigeToken() throws Exception {
        mockMvc.perform(get("/atendimento/abertos"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void consultaDeStatusExigeToken() throws Exception {
        mockMvc.perform(get("/atendimento/{id}/status", ORDEM_ID))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clientePodeConsultarStatusDaPropriaOrdem() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));

        mockMvc.perform(get("/atendimento/{id}/status", ORDEM_ID).with(tokenDoCliente(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void clienteNaoPodeConsultarStatusDeOrdemDeOutroCliente() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));

        mockMvc.perform(get("/atendimento/{id}/status", ORDEM_ID).with(tokenDoCliente(2L)))
                .andExpect(status().isNotFound());
    }

    @Test
    void funcionarioPodeConsultarStatusDeQualquerOrdem() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));

        mockMvc.perform(get("/atendimento/{id}/status", ORDEM_ID).with(jwt().authorities(() -> "ROLE_MECANICO")))
                .andExpect(status().isOk());
    }

    @Test
    void apenasClientePodeListarSuasOrdens() throws Exception {
        when(atendimentoUseCase.listarAtendimentosDoCliente(1L)).thenReturn(List.of(ordemDoCliente(1L)));

        mockMvc.perform(get("/atendimento/cliente/minhas"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/atendimento/cliente/minhas").with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/atendimento/cliente/minhas").with(tokenDoCliente(1L)))
                .andExpect(status().isOk());
    }

    @Test
    void clienteNaoPodeAcessarEndpointsDeFuncionario() throws Exception {
        mockMvc.perform(get("/atendimento/abertos").with(tokenDoCliente(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/atendimento/{id}/entregar", ORDEM_ID).with(tokenDoCliente(1L)))
                .andExpect(status().isForbidden());

        mockMvc.perform(iniciar().with(tokenDoCliente(1L)))
                .andExpect(status().isForbidden());
    }

    @Test
    void relatorioTempoMedioServicosEhRestritoAoAdmin() throws Exception {
        when(atendimentoUseCase.listarTempoMedioExecucaoServicos()).thenReturn(List.of());

        mockMvc.perform(get("/atendimento/relatorios/tempo-medio-servicos"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/atendimento/relatorios/tempo-medio-servicos")
                        .with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/atendimento/relatorios/tempo-medio-servicos")
                        .with(jwt().authorities(() -> "ROLE_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void atendentePodeEntregarOrdemServico() throws Exception {
        when(atendimentoUseCase.entregarVeiculo(ORDEM_ID)).thenReturn(ordem(Status.ENTREGUE));

        mockMvc.perform(post("/atendimento/{id}/entregar", ORDEM_ID)
                        .with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isOk());
    }

    @Test
    void templatesSaoRestritosAoAdmin() throws Exception {
        when(templateUseCase.buscarTodos()).thenReturn(List.of());

        mockMvc.perform(get("/templates")).andExpect(status().isUnauthorized());

        mockMvc.perform(get("/templates")
                        .with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/templates")
                        .with(jwt().authorities(() -> "ROLE_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void recusaDoOrcamentoExigeToken() throws Exception {
        mockMvc.perform(post("/atendimento/{id}/recusar-orcamento", ORDEM_ID))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clientePodeRecusarOrcamentoDaPropriaOrdem() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));
        when(sagaUseCase.recusarOrcamento(ORDEM_ID)).thenReturn(ordem(Status.AGUARDANDO_PAGAMENTO));

        mockMvc.perform(post("/atendimento/{id}/recusar-orcamento", ORDEM_ID).with(tokenDoCliente(1L)))
                .andExpect(status().isAccepted());
    }

    @Test
    void clienteNaoPodeRecusarOrcamentoDeOutroCliente() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));

        mockMvc.perform(post("/atendimento/{id}/recusar-orcamento", ORDEM_ID).with(tokenDoCliente(2L)))
                .andExpect(status().isNotFound());

        verifyNoInteractions(sagaUseCase);
    }

    @Test
    void atendentePodeRecusarOrcamentoEMecanicoNao() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));
        when(sagaUseCase.recusarOrcamento(ORDEM_ID)).thenReturn(ordem(Status.AGUARDANDO_PAGAMENTO));

        mockMvc.perform(post("/atendimento/{id}/recusar-orcamento", ORDEM_ID)
                        .with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isAccepted());
        mockMvc.perform(post("/atendimento/{id}/recusar-orcamento", ORDEM_ID)
                        .with(jwt().authorities(() -> "ROLE_MECANICO")))
                .andExpect(status().isForbidden());
    }

    @Test
    void recusaForaDoPrazoDevolveConflito() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));
        when(sagaUseCase.recusarOrcamento(ORDEM_ID)).thenThrow(new RecusaIndisponivelException());

        mockMvc.perform(post("/atendimento/{id}/recusar-orcamento", ORDEM_ID).with(tokenDoCliente(1L)))
                .andExpect(status().isConflict());
    }

    @Test
    void iniciarEEntregarSaoRestritosAoAtendente() throws Exception {
        mockMvc.perform(iniciar()).andExpect(status().isUnauthorized());
        mockMvc.perform(iniciar().with(jwt().authorities(() -> "ROLE_MECANICO"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/atendimento/{id}/entregar", ORDEM_ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/atendimento/{id}/entregar", ORDEM_ID).with(jwt().authorities(() -> "ROLE_MECANICO")))
                .andExpect(status().isForbidden());
    }

    @Test
    void atendenteEMecanicoPodemListarAbertos() throws Exception {
        for (String papel : List.of("ROLE_ATENDENTE", "ROLE_MECANICO")) {
            mockMvc.perform(get("/atendimento/abertos").with(jwt().authorities(() -> papel)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void consultaDaOrdemExigeTokenDoDonoOuDeFuncionario() throws Exception {
        when(atendimentoUseCase.buscarPorId(ORDEM_ID)).thenReturn(ordemDoCliente(1L));

        mockMvc.perform(get("/atendimento/{id}", ORDEM_ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/atendimento/{id}", ORDEM_ID).with(tokenDoCliente(2L))).andExpect(status().isNotFound());
        mockMvc.perform(get("/atendimento/{id}", ORDEM_ID).with(tokenDoCliente(1L))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"aprovar", "cancelar", "decisao-orcamento", "finalizar", "diagnostico"})
    void rotasRemovidasDevolvem404(String rota) throws Exception {
        mockMvc.perform(post("/atendimento/{id}/" + rota, ORDEM_ID).with(jwt().authorities(() -> "ROLE_ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void corpoOuCodigoInvalidoDevolve400() throws Exception {
        mockMvc.perform(iniciar().content("""
                        {"cliente": 1, "veiculo": 2, "relatoCliente": "x", "insumos": [{"insumo": " ", "quantidade": 1}]}
                        """).with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(iniciar().content("{").with(jwt().authorities(() -> "ROLE_ATENDENTE")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/templates/AUTORIZAR_ORCAMENTO").with(jwt().authorities(() -> "ROLE_ADMIN")))
                .andExpect(status().isBadRequest());
    }

    private MockHttpServletRequestBuilder iniciar() {
        return post("/atendimento/iniciar").contentType(MediaType.APPLICATION_JSON)
                .content("{\"cliente\": 1, \"veiculo\": 2, \"relatoCliente\": \"Não liga\"}");
    }

    private OrdemServico ordemDoCliente(Long clienteId) {
        return OrdemServico.builder()
                .id(ORDEM_ID)
                .clienteId(clienteId)
                .status(Status.RECEBIDA)
                .build();
    }

    private RequestPostProcessor tokenDoCliente(Long clienteId) {
        return jwt().jwt(token -> token.claim("cliente_id", clienteId)).authorities(() -> "ROLE_CLIENTE");
    }

    private OrdemServico ordem(Status status) {
        return OrdemServico.builder()
                .id(ORDEM_ID)
                .status(status)
                .build();
    }

    @TestConfiguration
    static class MockConfig {
        @Bean
        AtendimentoUseCase atendimentoUseCase() {
            return Mockito.mock(AtendimentoUseCase.class);
        }

        @Bean
        SagaUseCase sagaUseCase() {
            return Mockito.mock(SagaUseCase.class);
        }

        @Bean
        TemplateUseCase templateUseCase() {
            return Mockito.mock(TemplateUseCase.class);
        }
    }
}
