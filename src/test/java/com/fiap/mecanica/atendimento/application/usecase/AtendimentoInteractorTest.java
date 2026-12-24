package com.fiap.mecanica.atendimento.application.usecase;

import com.fiap.mecanica.atendimento.application.command.InsumoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.command.ServicoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.port.out.AtendimentoMetricasGateway;
import com.fiap.mecanica.atendimento.application.port.out.ClienteIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.ComandoGateway;
import com.fiap.mecanica.atendimento.application.port.out.EstoqueIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.NotificationGateway;
import com.fiap.mecanica.atendimento.application.port.out.OrdemServicoGateway;
import com.fiap.mecanica.atendimento.application.port.out.SagaGateway;
import com.fiap.mecanica.atendimento.application.port.out.ServicoIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.TransacaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.VeiculoIntegracaoGateway;
import com.fiap.mecanica.atendimento.domain.CodigoTemplate;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import com.fiap.mecanica.atendimento.domain.OrdemServicoInsumo;
import com.fiap.mecanica.atendimento.domain.OrdemServicoServico;
import com.fiap.mecanica.atendimento.domain.Orcamento;
import com.fiap.mecanica.atendimento.domain.Status;
import com.fiap.mecanica.atendimento.domain.TempoMedioExecucaoServico;
import com.fiap.mecanica.atendimento.domain.TrocaStatus;
import com.fiap.mecanica.atendimento.domain.saga.ComandoSaga;
import com.fiap.mecanica.atendimento.domain.saga.EstadoSaga;
import com.fiap.mecanica.atendimento.exception.ClienteNaoEncontradoException;
import com.fiap.mecanica.atendimento.exception.InsumoNaoEncontradoException;
import com.fiap.mecanica.atendimento.exception.OrdemServicoNaoEncontradaException;
import com.fiap.mecanica.atendimento.exception.TransicaoInvalidaException;
import com.fiap.mecanica.atendimento.exception.VeiculoInativoException;
import com.fiap.mecanica.atendimento.exception.VeiculoNaoEncontradoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AtendimentoInteractorTest {

    private static final Long ID_CLIENTE = 1L;
    private static final Long ID_VEICULO = 2L;
    private static final Long ID_SERVICO = 3L;
    private static final String ID_INSUMO = "insumo-4";
    private static final Long ID_INEXISTENTE = 99L;
    private static final String UUID_ORDEM = "550e8400-e29b-41d4-a716-446655440000";
    private static final String RELATO = "Problema relatado pelo cliente";
    private static final String EMAIL_CLIENTE = "joao@email.com";

    @Mock
    private OrdemServicoGateway ordemServicoGateway;

    @Mock
    private ClienteIntegracaoGateway clienteIntegracaoGateway;

    @Mock
    private VeiculoIntegracaoGateway veiculoIntegracaoGateway;

    @Mock
    private ServicoIntegracaoGateway servicoIntegracaoGateway;

    @Mock
    private EstoqueIntegracaoGateway estoqueIntegracaoGateway;

    @Mock
    private SagaGateway sagaGateway;

    @Mock
    private ComandoGateway comandoGateway;

    @Spy
    private TransacaoGateway transacaoGateway = new TransacaoGateway() {
        @Override
        public <T> T executar(Supplier<T> operacao) {
            return operacao.get();
        }
    };

    @Mock
    private NotificationGateway notificationGateway;

    @Mock
    private AtendimentoMetricasGateway metricasGateway;

    @InjectMocks
    private AtendimentoInteractor atendimentoInteractor;

    @Captor
    private ArgumentCaptor<OrdemServico> ordemServicoCaptor;

    // ===================== iniciarAtendimento =====================

    @Test
    void deveIniciarAtendimentoSemServicosEInsumos() {
        ClienteIntegracaoGateway.ClienteIntegracao cliente = criarCliente();
        OrdemServico ordemSalva = criarOrdemServico();

        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(cliente);
        when(ordemServicoGateway.salvar(any(OrdemServico.class))).thenReturn(ordemSalva);

        OrdemServico resultado = atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, null, null);

        assertThat(resultado).isNotNull();
        assertThat(resultado.getId()).isEqualTo(UUID_ORDEM);

        verify(clienteIntegracaoGateway).buscarCliente(ID_CLIENTE);
        verify(veiculoIntegracaoGateway).buscarVeiculo(ID_VEICULO);
        verify(ordemServicoGateway).salvar(ordemServicoCaptor.capture());

        OrdemServico capturada = ordemServicoCaptor.getValue();
        assertThat(capturada.getClienteId()).isEqualTo(ID_CLIENTE);
        assertThat(capturada.getVeiculoId()).isEqualTo(ID_VEICULO);
        assertThat(capturada.getStatus()).isEqualTo(Status.RECEBIDA);
        verify(metricasGateway).registrarOrdemCriada();
        verify(metricasGateway).registrarSagaIniciada();
        verifyNoMoreInteractions(metricasGateway);
    }

    @Test
    void deveIniciarAtendimentoComServicosComSucesso() {
        ServicoIntegracaoGateway.ServicoIntegracao servico = criarServico();
        OrdemServico ordemSalva = criarOrdemServico();

        List<ServicoQuantidadeCommand> servicosRequest = List.of(new ServicoQuantidadeCommand(ID_SERVICO, 2));

        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        when(servicoIntegracaoGateway.buscarServico(ID_SERVICO)).thenReturn(servico);
        when(ordemServicoGateway.salvar(any(OrdemServico.class))).thenReturn(ordemSalva);

        OrdemServico resultado = atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, servicosRequest, null);

        assertThat(resultado).isNotNull();
        assertThat(resultado.getId()).isEqualTo(UUID_ORDEM);

        verify(servicoIntegracaoGateway).buscarServico(ID_SERVICO);
        verify(ordemServicoGateway).salvar(any(OrdemServico.class));
        verifyNoInteractions(estoqueIntegracaoGateway);
    }

    @Test
    void deveIniciarAtendimentoComInsumosComSucesso() {
        EstoqueIntegracaoGateway.InsumoIntegracao insumo = criarInsumo();
        OrdemServico ordemSalva = criarOrdemServico();

        List<InsumoQuantidadeCommand> insumosRequest = List.of(new InsumoQuantidadeCommand(ID_INSUMO, 3));

        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        when(estoqueIntegracaoGateway.buscarInsumo(ID_INSUMO)).thenReturn(insumo);
        when(ordemServicoGateway.salvar(any(OrdemServico.class))).thenReturn(ordemSalva);

        OrdemServico resultado = atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, null, insumosRequest);

        assertThat(resultado).isNotNull();
        assertThat(resultado.getId()).isEqualTo(UUID_ORDEM);

        verify(estoqueIntegracaoGateway).buscarInsumo(ID_INSUMO);
        verify(ordemServicoGateway).salvar(any(OrdemServico.class));
        verifyNoInteractions(servicoIntegracaoGateway);
    }

    @Test
    void deveIniciarAtendimentoComServicosEInsumosComSucesso() {
        List<ServicoQuantidadeCommand> servicosRequest = List.of(new ServicoQuantidadeCommand(ID_SERVICO, 1));
        List<InsumoQuantidadeCommand> insumosRequest = List.of(new InsumoQuantidadeCommand(ID_INSUMO, 2));

        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        when(servicoIntegracaoGateway.buscarServico(ID_SERVICO)).thenReturn(criarServico());
        when(estoqueIntegracaoGateway.buscarInsumo(ID_INSUMO)).thenReturn(criarInsumo());
        when(ordemServicoGateway.salvar(any(OrdemServico.class))).thenReturn(criarOrdemServico());

        OrdemServico resultado = atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, servicosRequest, insumosRequest);

        assertThat(resultado).isNotNull();
        verify(servicoIntegracaoGateway).buscarServico(ID_SERVICO);
        verify(estoqueIntegracaoGateway).buscarInsumo(ID_INSUMO);
        verify(ordemServicoGateway).salvar(any(OrdemServico.class));
    }

    @Test
    void deveLancarClienteNaoEncontradoExceptionQuandoClienteNaoExistir() {
        when(clienteIntegracaoGateway.buscarCliente(ID_INEXISTENTE))
                .thenThrow(new ClienteNaoEncontradoException(ID_INEXISTENTE));

        assertThatThrownBy(() -> atendimentoInteractor.iniciarAtendimento(ID_INEXISTENTE, ID_VEICULO, RELATO, null, null))
                .isInstanceOf(ClienteNaoEncontradoException.class);

        verify(ordemServicoGateway, never()).salvar(any());
    }

    @Test
    void deveLancarVeiculoNaoEncontradoExceptionQuandoVeiculoNaoExistir() {
        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        doThrow(new VeiculoNaoEncontradoException(ID_INEXISTENTE))
                .when(veiculoIntegracaoGateway).buscarVeiculo(ID_INEXISTENTE);

        assertThatThrownBy(() -> atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_INEXISTENTE, RELATO, null, null))
                .isInstanceOf(VeiculoNaoEncontradoException.class);

        verify(ordemServicoGateway, never()).salvar(any());
    }

    @Test
    void deveLancarVeiculoInativoExceptionQuandoVeiculoEstiverInativo() {
        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        doThrow(new VeiculoInativoException(ID_VEICULO))
                .when(veiculoIntegracaoGateway).buscarVeiculo(ID_VEICULO);

        assertThatThrownBy(() -> atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, null, null))
                .isInstanceOf(VeiculoInativoException.class);

        verify(ordemServicoGateway, never()).salvar(any());
    }

    @Test
    void deveLancarInsumoNaoEncontradoExceptionQuandoInsumoNaoExistir() {
        List<InsumoQuantidadeCommand> insumosRequest = List.of(new InsumoQuantidadeCommand("insumo-99", 1));

        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        when(estoqueIntegracaoGateway.buscarInsumo("insumo-99")).thenThrow(new InsumoNaoEncontradoException("insumo-99"));

        assertThatThrownBy(() -> atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, null, insumosRequest))
                .isInstanceOf(InsumoNaoEncontradoException.class);

        verify(ordemServicoGateway, never()).salvar(any());
    }

    // ===================== buscarPorId =====================

    @Test
    void deveBuscarOrdemServicoPorIdComSucesso() {
        OrdemServico ordemServico = criarOrdemServico();

        when(ordemServicoGateway.buscarPorId(UUID_ORDEM)).thenReturn(Optional.of(ordemServico));

        OrdemServico resultado = atendimentoInteractor.buscarPorId(UUID_ORDEM);

        assertThat(resultado).isNotNull();
        assertThat(resultado.getId()).isEqualTo(UUID_ORDEM);
        assertThat(resultado.getStatus()).isEqualTo(Status.RECEBIDA);
        assertThat(resultado.getClienteId()).isEqualTo(ID_CLIENTE);
        assertThat(resultado.getVeiculoId()).isEqualTo(ID_VEICULO);

        verify(ordemServicoGateway).buscarPorId(UUID_ORDEM);
    }

    @Test
    void deveLancarOrdemServicoNaoEncontradaExceptionQuandoIdNaoExistir() {
        String idInexistente = "id-inexistente";

        when(ordemServicoGateway.buscarPorId(idInexistente)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> atendimentoInteractor.buscarPorId(idInexistente))
                .isInstanceOf(OrdemServicoNaoEncontradaException.class);

        verify(ordemServicoGateway).buscarPorId(idInexistente);
    }

    // ===================== listarAtendimentosEmAberto =====================

    @Test
    void deveListarAtendimentosEmAbertoComSucesso() {
        OrdemServico os1 = OrdemServico.builder()
                .id("os-1")
                .status(Status.RECEBIDA)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();
        OrdemServico os2 = OrdemServico.builder()
                .id("os-2")
                .status(Status.EM_DIAGNOSTICO)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();

        when(ordemServicoGateway.buscarTodosPorStatusNotIn(List.of(Status.FINALIZADA, Status.ENTREGUE, Status.CANCELADA))).thenReturn(List.of(os1, os2));

        List<OrdemServico> resultado = atendimentoInteractor.listarAtendimentosEmAberto();

        assertThat(resultado).hasSize(2);
        assertThat(resultado).extracting(OrdemServico::getId).containsExactly("os-2", "os-1");
        verify(ordemServicoGateway).buscarTodosPorStatusNotIn(List.of(Status.FINALIZADA, Status.ENTREGUE, Status.CANCELADA));
    }

    @Test
    void deveOrdenarAtendimentosEmAbertoPorPrioridadeDeStatusEDataDeCriacaoMaisAntiga() {
        LocalDateTime agora = LocalDateTime.now();

        OrdemServico recebidaMaisAntiga = OrdemServico.builder()
                .id("recebida-antiga")
                .status(Status.RECEBIDA)
                .dataCriacao(agora.minusDays(2))
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();
        OrdemServico recebidaMaisRecente = OrdemServico.builder()
                .id("recebida-recente")
                .status(Status.RECEBIDA)
                .dataCriacao(agora.minusDays(1))
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();
        OrdemServico aguardandoPagamento = OrdemServico.builder()
                .id("aguardando-pagamento")
                .status(Status.AGUARDANDO_PAGAMENTO)
                .dataCriacao(agora)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();
        OrdemServico emExecucao = OrdemServico.builder()
                .id("em-execucao")
                .status(Status.EM_EXECUCAO)
                .dataCriacao(agora)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();

        when(ordemServicoGateway.buscarTodosPorStatusNotIn(List.of(Status.FINALIZADA, Status.ENTREGUE, Status.CANCELADA)))
                .thenReturn(List.of(recebidaMaisRecente, recebidaMaisAntiga, aguardandoPagamento, emExecucao));

        List<OrdemServico> resultado = atendimentoInteractor.listarAtendimentosEmAberto();

        assertThat(resultado).extracting(OrdemServico::getId)
                .containsExactly("em-execucao", "aguardando-pagamento", "recebida-antiga", "recebida-recente");
    }

    // ===================== listarAtendimentosDoCliente =====================

    @Test
    void deveListarAtendimentosDoClienteDaMaisRecenteParaMaisAntiga() {
        LocalDateTime agora = LocalDateTime.now();
        OrdemServico antiga = OrdemServico.builder().id("antiga").clienteId(ID_CLIENTE).dataCriacao(agora.minusDays(3)).build();
        OrdemServico recente = OrdemServico.builder().id("recente").clienteId(ID_CLIENTE).dataCriacao(agora.minusDays(1)).build();
        OrdemServico semData = OrdemServico.builder().id("sem-data").clienteId(ID_CLIENTE).build();
        when(ordemServicoGateway.buscarTodosPorClienteId(ID_CLIENTE)).thenReturn(List.of(semData, antiga, recente));

        List<OrdemServico> resultado = atendimentoInteractor.listarAtendimentosDoCliente(ID_CLIENTE);

        assertThat(resultado).extracting(OrdemServico::getId).containsExactly("recente", "antiga", "sem-data");
        verify(ordemServicoGateway).buscarTodosPorClienteId(ID_CLIENTE);
    }

    @Test
    void deveRetornarListaVaziaQuandoClienteNaoTiverAtendimentos() {
        when(ordemServicoGateway.buscarTodosPorClienteId(ID_CLIENTE)).thenReturn(List.of());

        assertThat(atendimentoInteractor.listarAtendimentosDoCliente(ID_CLIENTE)).isEmpty();
    }

    @Test
    void deveListarTempoMedioExecucaoServicosComSucesso() {
        OrdemServico ordem1 = criarOrdemServicoConcluida(
                Status.FINALIZADA, 120L,
                criarOrdemServicoServico(10L, "Troca de oleo", 1)
        );
        OrdemServico ordem2 = criarOrdemServicoConcluida(
                Status.ENTREGUE, 60L,
                criarOrdemServicoServico(10L, "Troca de oleo", 2),
                criarOrdemServicoServico(11L, "Alinhamento", 1)
        );

        when(ordemServicoGateway.buscarTodosPorStatusIn(List.of(Status.FINALIZADA, Status.ENTREGUE)))
                .thenReturn(List.of(ordem1, ordem2));

        List<TempoMedioExecucaoServico> resultado = atendimentoInteractor.listarTempoMedioExecucaoServicos();

        assertThat(resultado).hasSize(2);

        TempoMedioExecucaoServico indicadorAlinhamento = resultado.getFirst();
        assertThat(indicadorAlinhamento.getServicoId()).isEqualTo(11L);
        assertThat(indicadorAlinhamento.getNome()).isEqualTo("Alinhamento");
        assertThat(indicadorAlinhamento.getOrdensFinalizadas()).isEqualTo(1L);
        assertThat(indicadorAlinhamento.getTempoMedioExecucaoMinutos()).isEqualTo(60L);

        TempoMedioExecucaoServico indicadorTrocaOleo = resultado.get(1);
        assertThat(indicadorTrocaOleo.getServicoId()).isEqualTo(10L);
        assertThat(indicadorTrocaOleo.getNome()).isEqualTo("Troca de oleo");
        assertThat(indicadorTrocaOleo.getOrdensFinalizadas()).isEqualTo(2L);
        assertThat(indicadorTrocaOleo.getTempoMedioExecucaoMinutos()).isEqualTo(90L);

        verify(ordemServicoGateway).buscarTodosPorStatusIn(List.of(Status.FINALIZADA, Status.ENTREGUE));
    }

    @Test
    void deveIgnorarOrdensSemHistoricoDeEventosNoTempoMedioExecucaoServicos() {
        OrdemServico ordemSemHistorico = criarOrdemServicoConcluida(
                Status.FINALIZADA, null,
                criarOrdemServicoServico(ID_SERVICO, "Troca de oleo", 1)
        );

        when(ordemServicoGateway.buscarTodosPorStatusIn(List.of(Status.FINALIZADA, Status.ENTREGUE)))
                .thenReturn(List.of(ordemSemHistorico));

        List<TempoMedioExecucaoServico> resultado = atendimentoInteractor.listarTempoMedioExecucaoServicos();

        assertThat(resultado).isEmpty();
        verify(ordemServicoGateway).buscarTodosPorStatusIn(List.of(Status.FINALIZADA, Status.ENTREGUE));
    }

    @Test
    void deveIgnorarOrdensComHistoricoIncompletoNoTempoMedioExecucaoServicos() {
        OrdemServico ordemComHistoricoIncompleto = criarOrdemServicoConcluida(
                Status.FINALIZADA, null,
                criarOrdemServicoServico(ID_SERVICO, "Troca de oleo", 1)
        );
        ordemComHistoricoIncompleto.getHistoricoDeEventos().add(
                TrocaStatus.builder().novoStatus(Status.EM_EXECUCAO).dataHora(LocalDateTime.now()).build());

        when(ordemServicoGateway.buscarTodosPorStatusIn(List.of(Status.FINALIZADA, Status.ENTREGUE)))
                .thenReturn(List.of(ordemComHistoricoIncompleto));

        List<TempoMedioExecucaoServico> resultado = atendimentoInteractor.listarTempoMedioExecucaoServicos();

        assertThat(resultado).isEmpty();
    }

    @Test
    void deveIgnorarOrdensSemOrcamentoNoTempoMedio() {
        OrdemServico ordemSemOrcamento = OrdemServico.builder()
                .id(UUID_ORDEM)
                .status(Status.FINALIZADA)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .build();

        when(ordemServicoGateway.buscarTodosPorStatusIn(List.of(Status.FINALIZADA, Status.ENTREGUE)))
                .thenReturn(List.of(ordemSemOrcamento));

        List<TempoMedioExecucaoServico> resultado = atendimentoInteractor.listarTempoMedioExecucaoServicos();

        assertThat(resultado).isEmpty();
    }

    @Test
    void deveEvitarDuplicatasAoIniciarAtendimentoComListaDuplicada() {
        List<ServicoQuantidadeCommand> servicosRequest = List.of(
                new ServicoQuantidadeCommand(ID_SERVICO, 1),
                new ServicoQuantidadeCommand(ID_SERVICO, 2)
        );
        List<InsumoQuantidadeCommand> insumosRequest = List.of(
                new InsumoQuantidadeCommand(ID_INSUMO, 3),
                new InsumoQuantidadeCommand(ID_INSUMO, 4)
        );

        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        when(servicoIntegracaoGateway.buscarServico(ID_SERVICO)).thenReturn(criarServico());
        when(estoqueIntegracaoGateway.buscarInsumo(ID_INSUMO)).thenReturn(criarInsumo());
        when(ordemServicoGateway.salvar(any(OrdemServico.class))).thenReturn(criarOrdemServico());

        atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, servicosRequest, insumosRequest);

        verify(ordemServicoGateway).salvar(ordemServicoCaptor.capture());
        OrdemServico capturada = ordemServicoCaptor.getValue();

        assertThat(capturada.getOrcamento().getServicos()).hasSize(1);
        assertThat(capturada.getOrcamento().getServicos().getFirst().getQuantidade()).isEqualTo(3);

        assertThat(capturada.getOrcamento().getInsumos()).hasSize(1);
        assertThat(capturada.getOrcamento().getInsumos().getFirst().getQuantidade()).isEqualTo(7);
    }

    @Test
    void deveIniciarASagaECopiarOContatoDoClienteAoIniciarAtendimento() {
        when(clienteIntegracaoGateway.buscarCliente(ID_CLIENTE)).thenReturn(criarCliente());
        when(ordemServicoGateway.salvar(any(OrdemServico.class))).thenAnswer(invocacao -> {
            OrdemServico nova = invocacao.getArgument(0);
            nova.setId(UUID_ORDEM);
            return nova;
        });

        OrdemServico resultado = atendimentoInteractor.iniciarAtendimento(ID_CLIENTE, ID_VEICULO, RELATO, null, null);

        assertThat(resultado.getClienteNome()).isEqualTo("João Silva");
        assertThat(resultado.getClienteEmail()).isEqualTo(EMAIL_CLIENTE);
        verify(sagaGateway).salvar(argThat(saga -> saga.getOsId().equals(UUID_ORDEM)
                && saga.getEstado() == EstadoSaga.DIAGNOSTICO));
        verify(comandoGateway).registrar(ComandoSaga.ABRIR_EXECUCAO, UUID_ORDEM, Map.of(
                "veiculoId", ID_VEICULO, "relatoCliente", RELATO, "servicos", List.of(), "insumos", List.of()));
        verify(metricasGateway).registrarSagaIniciada();
    }

    // ===================== entregarVeiculo =====================

    @Test
    void deveEntregarVeiculoENotificarOCliente() {
        OrdemServico ordemServico = criarOrdemServico();
        ordemServico.setStatus(Status.FINALIZADA);
        when(ordemServicoGateway.buscarPorId(UUID_ORDEM)).thenReturn(Optional.of(ordemServico));
        when(ordemServicoGateway.salvar(ordemServico)).thenReturn(ordemServico);

        OrdemServico resultado = atendimentoInteractor.entregarVeiculo(UUID_ORDEM);

        assertThat(resultado.getStatus()).isEqualTo(Status.ENTREGUE);
        verify(notificationGateway).notificarCliente(CodigoTemplate.VEICULO_RETIRADO, EMAIL_CLIENTE);
        verify(metricasGateway).registrarTransicao(eq(Status.FINALIZADA), eq(Status.ENTREGUE), any(Duration.class));
    }

    @Test
    void naoDeveNotificarDeNovoQuandoOVeiculoJaFoiEntregue() {
        OrdemServico ordemServico = criarOrdemServico();
        ordemServico.setStatus(Status.ENTREGUE);
        when(ordemServicoGateway.buscarPorId(UUID_ORDEM)).thenReturn(Optional.of(ordemServico));
        when(ordemServicoGateway.salvar(ordemServico)).thenReturn(ordemServico);

        atendimentoInteractor.entregarVeiculo(UUID_ORDEM);

        verifyNoInteractions(notificationGateway, metricasGateway);
    }

    @Test
    void naoDeveEntregarVeiculoAntesDeFinalizar() {
        OrdemServico ordemServico = criarOrdemServico();
        ordemServico.setStatus(Status.EM_EXECUCAO);
        when(ordemServicoGateway.buscarPorId(UUID_ORDEM)).thenReturn(Optional.of(ordemServico));

        assertThatThrownBy(() -> atendimentoInteractor.entregarVeiculo(UUID_ORDEM))
                .isInstanceOf(TransicaoInvalidaException.class);

        verify(ordemServicoGateway, never()).salvar(any());
    }

    private ClienteIntegracaoGateway.ClienteIntegracao criarCliente() {
        return new ClienteIntegracaoGateway.ClienteIntegracao(ID_CLIENTE, "João Silva", "12345678901", EMAIL_CLIENTE);
    }

    private ServicoIntegracaoGateway.ServicoIntegracao criarServico() {
        return new ServicoIntegracaoGateway.ServicoIntegracao(ID_SERVICO, "Troca de óleo", new BigDecimal("150.00"));
    }

    private EstoqueIntegracaoGateway.InsumoIntegracao criarInsumo() {
        return new EstoqueIntegracaoGateway.InsumoIntegracao(ID_INSUMO, "Óleo de motor", new BigDecimal("45.90"));
    }

    private OrdemServicoServico criarOrdemServicoServico(Long servicoId, String nome, int quantidade) {
        return OrdemServicoServico.builder()
                .servicoId(servicoId)
                .nomeServico(nome)
                .valorUnitario(new BigDecimal("150.00"))
                .quantidade(quantidade)
                .build();
    }

    private OrdemServico criarOrdemServicoConcluida(Status statusAtual, Long duracaoExecucaoMinutos, OrdemServicoServico... servicos) {
        OrdemServico ordemServico = OrdemServico.builder()
                .id(UUID_ORDEM)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .status(statusAtual)
                .build();

        if (duracaoExecucaoMinutos != null) {
            LocalDateTime inicioExecucao = LocalDateTime.now().minusMinutes(duracaoExecucaoMinutos);
            LocalDateTime fimExecucao = inicioExecucao.plusMinutes(duracaoExecucaoMinutos);
            ordemServico.getHistoricoDeEventos().add(
                    TrocaStatus.builder().novoStatus(Status.EM_EXECUCAO).dataHora(inicioExecucao).build());
            ordemServico.getHistoricoDeEventos().add(
                    TrocaStatus.builder().novoStatus(Status.FINALIZADA).dataHora(fimExecucao).build());
        }

        Orcamento orcamento = Orcamento.builder()
                .ordemServico(ordemServico)
                .servicos(new ArrayList<>())
                .insumos(new ArrayList<>())
                .build();
        for (OrdemServicoServico servico : servicos) {
            servico.setOrcamento(orcamento);
            orcamento.getServicos().add(servico);
        }
        ordemServico.setOrcamento(orcamento);
        return ordemServico;
    }

    private OrdemServico criarOrdemServico() {
        return OrdemServico.builder()
                .id(UUID_ORDEM)
                .clienteId(ID_CLIENTE)
                .veiculoId(ID_VEICULO)
                .relatoCliente(RELATO)
                .clienteEmail(EMAIL_CLIENTE)
                .orcamento(new Orcamento())
                .status(Status.RECEBIDA)
                .build();
    }
}
