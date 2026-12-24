package com.fiap.mecanica.atendimento.application.usecase;

import com.fiap.mecanica.atendimento.application.command.InsumoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.command.ServicoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.port.in.AtendimentoUseCase;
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
import com.fiap.mecanica.atendimento.domain.OrdemServicoServico;
import com.fiap.mecanica.atendimento.domain.Orcamento;
import com.fiap.mecanica.atendimento.domain.Status;
import com.fiap.mecanica.atendimento.domain.TempoMedioExecucaoServico;
import com.fiap.mecanica.atendimento.domain.TrocaStatus;
import com.fiap.mecanica.atendimento.domain.saga.Saga;
import com.fiap.mecanica.atendimento.exception.OrdemServicoNaoEncontradaException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

public class AtendimentoInteractor implements AtendimentoUseCase {

    private final OrdemServicoGateway ordemServicoGateway;
    private final ClienteIntegracaoGateway clienteIntegracaoGateway;
    private final VeiculoIntegracaoGateway veiculoIntegracaoGateway;
    private final ServicoIntegracaoGateway servicoIntegracaoGateway;
    private final EstoqueIntegracaoGateway estoqueIntegracaoGateway;
    private final SagaGateway sagaGateway;
    private final EmissorComandos emissorComandos;
    private final TransacaoGateway transacaoGateway;
    private final NotificationGateway notificationGateway;
    private final AtendimentoMetricasGateway metricasGateway;

    private static final Map<Status, Integer> PRIORIDADE_LISTAGEM = Map.of(
            Status.EM_EXECUCAO, 0,
            Status.AGUARDANDO_PAGAMENTO, 1,
            Status.EM_DIAGNOSTICO, 2,
            Status.RECEBIDA, 3
    );

    public AtendimentoInteractor(OrdemServicoGateway ordemServicoGateway,
                                  ClienteIntegracaoGateway clienteIntegracaoGateway,
                                  VeiculoIntegracaoGateway veiculoIntegracaoGateway,
                                  ServicoIntegracaoGateway servicoIntegracaoGateway,
                                  EstoqueIntegracaoGateway estoqueIntegracaoGateway,
                                  SagaGateway sagaGateway,
                                  ComandoGateway comandoGateway,
                                  TransacaoGateway transacaoGateway,
                                  NotificationGateway notificationGateway,
                                  AtendimentoMetricasGateway metricasGateway) {
        this.ordemServicoGateway = ordemServicoGateway;
        this.clienteIntegracaoGateway = clienteIntegracaoGateway;
        this.veiculoIntegracaoGateway = veiculoIntegracaoGateway;
        this.servicoIntegracaoGateway = servicoIntegracaoGateway;
        this.estoqueIntegracaoGateway = estoqueIntegracaoGateway;
        this.sagaGateway = sagaGateway;
        this.emissorComandos = new EmissorComandos(comandoGateway);
        this.transacaoGateway = transacaoGateway;
        this.notificationGateway = notificationGateway;
        this.metricasGateway = metricasGateway;
    }

    @Override
    public OrdemServico iniciarAtendimento(Long clienteId, Long veiculoId, String relatoCliente,
                                            List<ServicoQuantidadeCommand> servicos, List<InsumoQuantidadeCommand> insumos) {
        ClienteIntegracaoGateway.ClienteIntegracao cliente = clienteIntegracaoGateway.buscarCliente(clienteId);
        veiculoIntegracaoGateway.buscarVeiculo(veiculoId);

        OrdemServico ordemServico = OrdemServico.builder()
                .status(Status.RECEBIDA)
                .clienteId(clienteId)
                .clienteNome(cliente.nome())
                .clienteEmail(cliente.email())
                .veiculoId(veiculoId)
                .relatoCliente(relatoCliente)
                .dataCriacao(LocalDateTime.now())
                .build();

        Orcamento orcamento = Orcamento.builder()
                .ordemServico(ordemServico)
                .build();

        adicionarItensAoOrcamento(servicos, insumos, orcamento);

        ordemServico.setOrcamento(orcamento);
        OrdemServico salva = transacaoGateway.executar(() -> {
            OrdemServico nova = ordemServicoGateway.salvar(ordemServico);
            Saga saga = Saga.iniciar(nova.getId(), Instant.now());
            sagaGateway.salvar(saga);
            emissorComandos.emitirComandoDoEstado(saga, nova);
            return nova;
        });
        metricasGateway.registrarOrdemCriada();
        metricasGateway.registrarSagaIniciada();
        return salva;
    }

    @Override
    public OrdemServico buscarPorId(String id) {
        return findOrdemServico(id);
    }

    @Override
    public List<OrdemServico> listarAtendimentosEmAberto() {
        return ordemServicoGateway.buscarTodosPorStatusNotIn(
                        List.of(Status.FINALIZADA, Status.ENTREGUE, Status.CANCELADA))
                .stream()
                .sorted(Comparator
                        .comparing((OrdemServico os) -> PRIORIDADE_LISTAGEM.getOrDefault(os.getStatus(), Integer.MAX_VALUE))
                        .thenComparing(OrdemServico::getDataCriacao, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    @Override
    public List<OrdemServico> listarAtendimentosDoCliente(Long clienteId) {
        return ordemServicoGateway.buscarTodosPorClienteId(clienteId).stream()
                .sorted(Comparator.comparing(OrdemServico::getDataCriacao, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Override
    public List<TempoMedioExecucaoServico> listarTempoMedioExecucaoServicos() {
        Map<Long, TempoMedioServico> indicadores = new HashMap<>();
        List<OrdemServico> ordensConcluidas = ordemServicoGateway.buscarTodosPorStatusIn(
                List.of(Status.FINALIZADA, Status.ENTREGUE));

        for (OrdemServico ordemServico : ordensConcluidas) {
            if (ordemServico.getOrcamento() == null
                    || ordemServico.getOrcamento().getServicos() == null) {
                continue;
            }

            Long tempoExecucaoMinutos = calcularTempoExecucaoMinutos(ordemServico);
            if (tempoExecucaoMinutos == null) {
                continue;
            }

            for (OrdemServicoServico item : ordemServico.getOrcamento().getServicos()) {
                if (item.getServicoId() == null) {
                    continue;
                }

                TempoMedioServico indicador = indicadores.computeIfAbsent(
                        item.getServicoId(),
                        id -> new TempoMedioServico(item.getServicoId(), item.getNomeServico())
                );
                indicador.adicionar(tempoExecucaoMinutos);
            }
        }

        return indicadores.values().stream()
                .map(TempoMedioServico::toDomain)
                .sorted(Comparator.comparing(TempoMedioExecucaoServico::getNome,
                        Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();
    }

    private Long calcularTempoExecucaoMinutos(OrdemServico ordemServico) {
        if (ordemServico.getHistoricoDeEventos() == null) {
            return null;
        }

        LocalDateTime inicioExecucao = buscarDataHoraEvento(ordemServico, Status.EM_EXECUCAO);
        LocalDateTime fimExecucao = buscarDataHoraEvento(ordemServico, Status.FINALIZADA);

        if (inicioExecucao == null || fimExecucao == null) {
            return null;
        }

        return Duration.between(inicioExecucao, fimExecucao).toMinutes();
    }

    private LocalDateTime buscarDataHoraEvento(OrdemServico ordemServico, Status status) {
        return ordemServico.getHistoricoDeEventos().stream()
                .filter(evento -> evento.getNovoStatus() == status)
                .map(TrocaStatus::getDataHora)
                .findFirst()
                .orElse(null);
    }

    private void adicionarItensAoOrcamento(List<ServicoQuantidadeCommand> servicosRequest,
                                            List<InsumoQuantidadeCommand> insumosRequest,
                                            Orcamento orcamento) {
        if (servicosRequest != null) {
            servicosRequest.forEach(sq -> {
                ServicoIntegracaoGateway.ServicoIntegracao servico = servicoIntegracaoGateway.buscarServico(sq.servico());
                orcamento.adicionarServico(servico.id(), servico.nome(), servico.valor(), sq.quantidade());
            });
        }

        if (insumosRequest != null) {
            insumosRequest.forEach(iq -> {
                EstoqueIntegracaoGateway.InsumoIntegracao insumo = estoqueIntegracaoGateway.buscarInsumo(iq.insumo());
                orcamento.adicionarInsumo(insumo.id(), insumo.nome(), insumo.precoUnitario(), iq.quantidade());
            });
        }
    }

    @Override
    public OrdemServico entregarVeiculo(String id) {
        AtomicReference<MudancaStatus> mudanca = new AtomicReference<>();
        OrdemServico salva = transacaoGateway.executar(() -> {
            sagaGateway.buscarComTrava(id);
            OrdemServico ordemServico = findOrdemServico(id);
            mudanca.set(MudancaStatus.aplicar(ordemServico, Status.ENTREGUE).orElse(null));
            return ordemServicoGateway.salvar(ordemServico);
        });
        if (mudanca.get() != null) {
            mudanca.get().registrar(metricasGateway);
            notificationGateway.notificarCliente(CodigoTemplate.VEICULO_RETIRADO, salva.getClienteEmail());
        }
        return salva;
    }

    private OrdemServico findOrdemServico(String id) {
        return ordemServicoGateway.buscarPorId(id)
                .orElseThrow(() -> new OrdemServicoNaoEncontradaException(id));
    }

    private static class TempoMedioServico {
        private final Long servicoId;
        private final String nome;
        private long ordensFinalizadas;
        private long tempoTotalMinutos;

        private TempoMedioServico(Long servicoId, String nome) {
            this.servicoId = servicoId;
            this.nome = nome;
        }

        private void adicionar(Long tempoExecucaoMinutos) {
            ordensFinalizadas++;
            tempoTotalMinutos += tempoExecucaoMinutos;
        }

        private TempoMedioExecucaoServico toDomain() {
            long tempoMedioMinutos = BigDecimal.valueOf(tempoTotalMinutos)
                    .divide(BigDecimal.valueOf(ordensFinalizadas), 0, RoundingMode.HALF_UP)
                    .longValue();

            return TempoMedioExecucaoServico.builder()
                    .servicoId(servicoId)
                    .nome(nome)
                    .ordensFinalizadas(ordensFinalizadas)
                    .tempoMedioExecucaoMinutos(tempoMedioMinutos)
                    .build();
        }
    }
}
