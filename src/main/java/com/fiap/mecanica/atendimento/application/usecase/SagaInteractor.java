package com.fiap.mecanica.atendimento.application.usecase;

import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand;
import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand.InsumoFaltante;
import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import com.fiap.mecanica.atendimento.application.port.out.AtendimentoMetricasGateway;
import com.fiap.mecanica.atendimento.application.port.out.ComandoGateway;
import com.fiap.mecanica.atendimento.application.port.out.MensagemProcessadaGateway;
import com.fiap.mecanica.atendimento.application.port.out.NotificationGateway;
import com.fiap.mecanica.atendimento.application.port.out.OrdemServicoGateway;
import com.fiap.mecanica.atendimento.application.port.out.SagaGateway;
import com.fiap.mecanica.atendimento.application.port.out.TransacaoGateway;
import com.fiap.mecanica.atendimento.domain.CodigoTemplate;
import com.fiap.mecanica.atendimento.domain.Orcamento;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import com.fiap.mecanica.atendimento.domain.Status;
import com.fiap.mecanica.atendimento.domain.saga.EstadoSaga;
import com.fiap.mecanica.atendimento.domain.saga.EventoSaga;
import com.fiap.mecanica.atendimento.domain.saga.PrazosSaga;
import com.fiap.mecanica.atendimento.domain.saga.Saga;
import com.fiap.mecanica.atendimento.exception.OrdemServicoNaoEncontradaException;
import com.fiap.mecanica.atendimento.exception.RecusaIndisponivelException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class SagaInteractor implements SagaUseCase {

    private static final Logger LOGGER = LoggerFactory.getLogger(SagaInteractor.class);

    private final SagaGateway sagaGateway;
    private final OrdemServicoGateway ordemServicoGateway;
    private final MensagemProcessadaGateway mensagemProcessadaGateway;
    private final EmissorComandos emissorComandos;
    private final TransacaoGateway transacaoGateway;
    private final NotificationGateway notificationGateway;
    private final AtendimentoMetricasGateway metricasGateway;
    private final PrazosSaga prazos;

    public SagaInteractor(SagaGateway sagaGateway,
                          OrdemServicoGateway ordemServicoGateway,
                          MensagemProcessadaGateway mensagemProcessadaGateway,
                          ComandoGateway comandoGateway,
                          TransacaoGateway transacaoGateway,
                          NotificationGateway notificationGateway,
                          AtendimentoMetricasGateway metricasGateway,
                          PrazosSaga prazos) {
        this.sagaGateway = sagaGateway;
        this.ordemServicoGateway = ordemServicoGateway;
        this.mensagemProcessadaGateway = mensagemProcessadaGateway;
        this.emissorComandos = new EmissorComandos(comandoGateway);
        this.transacaoGateway = transacaoGateway;
        this.notificationGateway = notificationGateway;
        this.metricasGateway = metricasGateway;
        this.prazos = prazos;
    }

    @Override
    public void processarEvento(EventoParticipanteCommand evento) {
        transacaoGateway.executar(() -> aplicarEvento(evento)).forEach(Runnable::run);
    }

    @Override
    public OrdemServico recusarOrcamento(String osId) {
        List<Runnable> aposCommit = new ArrayList<>();
        OrdemServico atualizada = transacaoGateway.executar(() -> {
            Saga saga = sagaGateway.buscarComTrava(osId).orElseThrow(() -> new OrdemServicoNaoEncontradaException(osId));
            OrdemServico ordemServico = buscarOrdemServico(osId);
            EstadoSaga anterior = saga.getEstado();
            if (!saga.recusarOrcamento(Instant.now(), prazos)) {
                throw new RecusaIndisponivelException();
            }
            return concluirPasso(saga, anterior, ordemServico, aposCommit);
        });
        aposCommit.forEach(Runnable::run);
        return atualizada;
    }

    @Override
    public void verificarPrazos() {
        for (String osId : sagaGateway.buscarComPrazoVencido(Instant.now())) {
            try {
                transacaoGateway.executar(() -> aplicarPrazo(osId)).forEach(Runnable::run);
            } catch (RuntimeException ex) {
                LOGGER.error("Falha ao tratar prazo vencido da saga. osId={}", osId, ex);
            }
        }
    }

    private List<Runnable> aplicarEvento(EventoParticipanteCommand evento) {
        Saga saga = sagaGateway.buscarComTrava(evento.osId()).orElse(null);
        if (saga == null) {
            LOGGER.warn("Evento de OS desconhecida descartado. mensagem={}, tipo={}, osId={}",
                    evento.id(), evento.tipo().getTipo(), evento.osId());
            return List.of();
        }
        if (mensagemProcessadaGateway.foiProcessada(evento.id())) {
            LOGGER.info("Evento duplicado descartado. mensagem={}, tipo={}, osId={}",
                    evento.id(), evento.tipo().getTipo(), evento.osId());
            return List.of();
        }
        mensagemProcessadaGateway.registrar(evento.id(), evento.tipo().getTipo(), evento.osId());

        EstadoSaga anterior = saga.getEstado();
        if (!saga.receber(evento.tipo(), evento.dados().pagamentoId(), Instant.now(), prazos)) {
            LOGGER.warn("Evento sem efeito no estado atual descartado. mensagem={}, tipo={}, osId={}, estado={}",
                    evento.id(), evento.tipo().getTipo(), evento.osId(), anterior);
            return List.of();
        }
        List<Runnable> aposCommit = new ArrayList<>();
        OrdemServico ordemServico = buscarOrdemServico(evento.osId());
        aplicarDados(evento, ordemServico, aposCommit);
        concluirPasso(saga, anterior, ordemServico, aposCommit);
        return aposCommit;
    }

    private List<Runnable> aplicarPrazo(String osId) {
        Saga saga = sagaGateway.buscarComTrava(osId).orElseThrow(() -> new OrdemServicoNaoEncontradaException(osId));
        EstadoSaga anterior = saga.getEstado();
        if (!saga.vencerPrazo(Instant.now(), prazos)) {
            return List.of();
        }
        List<Runnable> aposCommit = new ArrayList<>();
        OrdemServico ordemServico = buscarOrdemServico(osId);
        if (saga.getEstado() == anterior) {
            LOGGER.warn("Etapa sem resposta: comando reenviado. osId={}, estado={}, reenvio={}",
                    osId, anterior, saga.getReenvios());
            emissorComandos.emitirComandoDoEstado(saga, ordemServico);
            sagaGateway.salvar(saga);
        } else {
            concluirPasso(saga, anterior, ordemServico, aposCommit);
        }
        return aposCommit;
    }

    private void aplicarDados(EventoParticipanteCommand evento, OrdemServico ordemServico, List<Runnable> aposCommit) {
        EventoParticipanteCommand.Dados dados = evento.dados();
        if (evento.tipo() == EventoSaga.DIAGNOSTICO_INICIADO || evento.tipo() == EventoSaga.DIAGNOSTICO_CONCLUIDO) {
            mudarStatus(ordemServico, Status.EM_DIAGNOSTICO, aposCommit);
        }
        if (evento.tipo() == EventoSaga.DIAGNOSTICO_CONCLUIDO) {
            ordemServico.setObservacoesDiagnostico(dados.observacoes());
            Orcamento orcamento = ordemServico.getOrcamento();
            orcamento.limparItens();
            dados.servicos().forEach(item -> orcamento.adicionarServico(
                    item.servicoId(), item.nome(), item.valorUnitario(), item.quantidade()));
            dados.insumos().forEach(item -> orcamento.adicionarInsumo(
                    item.insumoId(), item.nome(), item.precoUnitario(), item.quantidade()));
        }
        if (evento.tipo() == EventoSaga.ORCAMENTO_ENVIADO) {
            ordemServico.getOrcamento().setPrecoTotal(dados.valorTotal());
            ordemServico.setLinkPagamento(dados.linkPagamento());
        }
        if (evento.tipo() == EventoSaga.INSUMOS_INSUFICIENTES) {
            String faltantes = dados.faltantes().stream().map(this::descrever).collect(Collectors.joining("; "));
            aposCommit.add(() -> notificationGateway.notificarFuncionarios(CodigoTemplate.REPOSICAO_ESTOQUE, faltantes));
        }
        if (dados.motivo() != null) {
            LOGGER.warn("Participante informou falha. osId={}, tipo={}, motivo={}",
                    evento.osId(), evento.tipo().getTipo(), dados.motivo());
        }
    }

    private OrdemServico concluirPasso(Saga saga, EstadoSaga anterior, OrdemServico ordemServico, List<Runnable> aposCommit) {
        if (saga.getEstado() != anterior) {
            LOGGER.info("Saga mudou de estado. osId={}, de={}, para={}, motivo={}",
                    saga.getOsId(), anterior, saga.getEstado(), saga.getMotivo());
            refletirNaOrdemServico(saga, ordemServico, aposCommit);
            emissorComandos.emitirComandoDoEstado(saga, ordemServico);
        }
        sagaGateway.salvar(saga);
        return ordemServicoGateway.salvar(ordemServico);
    }

    private void refletirNaOrdemServico(Saga saga, OrdemServico ordemServico, List<Runnable> aposCommit) {
        switch (saga.getEstado()) {
            case AGUARDANDO_PAGAMENTO -> mudarStatus(ordemServico, Status.AGUARDANDO_PAGAMENTO, aposCommit);
            case REPARO -> mudarStatus(ordemServico, Status.EM_EXECUCAO, aposCommit);
            case CONCLUIDA -> {
                mudarStatus(ordemServico, Status.FINALIZADA, aposCommit);
                aposCommit.add(() -> metricasGateway.registrarSagaConcluida(saga.duracao()));
                aposCommit.add(() -> notificationGateway.notificarCliente(
                        CodigoTemplate.RETIRAR_VEICULO, ordemServico.getClienteEmail()));
            }
            case COMPENSADA -> {
                ordemServico.setMotivoCancelamento(saga.getMotivo());
                if (mudarStatus(ordemServico, Status.CANCELADA, aposCommit)) {
                    aposCommit.add(() -> metricasGateway.registrarSagaCompensada(saga.getMotivo(), saga.duracao()));
                }
            }
            case FALHA_COMPENSACAO -> aposCommit.add(() -> {
                metricasGateway.registrarFalhaCompensacao();
                LOGGER.error("Compensação da saga falhou e exige tratamento manual. osId={}, motivo={}",
                        saga.getOsId(), saga.getMotivo());
            });
            default -> {
            }
        }
    }

    private boolean mudarStatus(OrdemServico ordemServico, Status novo, List<Runnable> aposCommit) {
        return MudancaStatus.aplicar(ordemServico, novo)
                .map(mudanca -> aposCommit.add(() -> mudanca.registrar(metricasGateway)))
                .orElse(false);
    }

    private String descrever(InsumoFaltante faltante) {
        return "%s (solicitado: %d, disponível: %d)"
                .formatted(faltante.nome(), faltante.solicitado(), faltante.disponivel());
    }

    private OrdemServico buscarOrdemServico(String osId) {
        return ordemServicoGateway.buscarPorId(osId).orElseThrow(() -> new OrdemServicoNaoEncontradaException(osId));
    }
}
