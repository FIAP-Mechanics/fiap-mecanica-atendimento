package com.fiap.mecanica.atendimento.integracao;

import com.fiap.mecanica.atendimento.adapter.out.messaging.PublicadorOutbox;
import com.fiap.mecanica.atendimento.application.command.EventoParticipanteCommand;
import com.fiap.mecanica.atendimento.application.command.InsumoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.command.ServicoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.port.in.AtendimentoUseCase;
import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import com.fiap.mecanica.atendimento.application.port.in.TemplateUseCase;
import com.fiap.mecanica.atendimento.application.port.out.ClienteIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.EstoqueIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.ServicoIntegracaoGateway;
import com.fiap.mecanica.atendimento.application.port.out.VeiculoIntegracaoGateway;
import com.fiap.mecanica.atendimento.domain.CodigoTemplate;
import com.fiap.mecanica.atendimento.domain.MotivoCancelamento;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import com.fiap.mecanica.atendimento.domain.Status;
import com.fiap.mecanica.atendimento.domain.TemplateNotificacao;
import com.fiap.mecanica.atendimento.domain.saga.EventoSaga;
import com.fiap.mecanica.atendimento.exception.RecusaIndisponivelException;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class SagaIntegracaoTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine");

    static {
        POSTGRES.start();
        RABBIT.start();
    }

    private static final String FILA_EXECUCAO = "execucao.comandos";
    private static final String FILA_PAGAMENTO = "pagamento.comandos";
    private static final String DLQ = "atendimento.eventos.dlq";
    private static final Duration LIMITE = Duration.ofSeconds(15);
    private static final String ITENS = """
            {"observacoes":"Pastilhas gastas",
             "servicos":[{"servicoId":7,"nome":"Troca de pastilhas","valorUnitario":200.00,"quantidade":1}],
             "insumos":[{"insumoId":"ins-9","nome":"Pastilha","precoUnitario":80.50,"quantidade":2}],
             "campoNovo":true}""";
    private static final String ORCAMENTO = """
            {"valorTotal":361.00,"linkPagamento":"https://pagamento/1","expiraEm":"2026-12-25T12:00:00Z"}""";

    @MockitoBean
    private ClienteIntegracaoGateway clienteGateway;
    @MockitoBean
    private VeiculoIntegracaoGateway veiculoGateway;
    @MockitoBean
    private ServicoIntegracaoGateway servicoGateway;
    @MockitoBean
    private EstoqueIntegracaoGateway estoqueGateway;
    @MockitoBean
    private JavaMailSender mailSender;

    @Autowired
    private AtendimentoUseCase atendimento;
    @Autowired
    private SagaUseCase saga;
    @Autowired
    private TemplateUseCase templates;
    @Autowired
    private PublicadorOutbox publicadorOutbox;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private AmqpAdmin admin;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private MeterRegistry metricas;

    @BeforeEach
    void preparar() {
        declararFila(FILA_EXECUCAO, "mecanica.comandos", "execucao.#");
        declararFila(FILA_PAGAMENTO, "mecanica.comandos", "pagamento.#");
        await().atMost(LIMITE).until(() -> contar("select count(*) from outbox where publicada_em is null") == 0);
        admin.purgeQueue(FILA_EXECUCAO);
        admin.purgeQueue(FILA_PAGAMENTO);
        admin.purgeQueue(DLQ);
        when(clienteGateway.buscarCliente(1L)).thenReturn(
                new ClienteIntegracaoGateway.ClienteIntegracao(1L, "José", "123", "jose@email.com"));
        when(servicoGateway.buscarServico(5L)).thenReturn(
                new ServicoIntegracaoGateway.ServicoIntegracao(5L, "Alinhamento", new BigDecimal("150.00")));
        when(estoqueGateway.buscarInsumo("ins-1")).thenReturn(
                new EstoqueIntegracaoGateway.InsumoIntegracao("ins-1", "Óleo", new BigDecimal("45.90")));
        if (templates.buscarTodos().isEmpty()) {
            templates.cadastrar(template(CodigoTemplate.RETIRAR_VEICULO, "Pronto para retirada"));
            templates.cadastrar(template(CodigoTemplate.REPOSICAO_ESTOQUE, "Repor: %s"));
        }
    }

    @Test
    void deveConcluirASagaPeloBroker() {
        String osId = atendimento.iniciarAtendimento(1L, 2L, "Freio ruim",
                List.of(new ServicoQuantidadeCommand(5L, 1)), List.of(new InsumoQuantidadeCommand("ins-1", 3))).getId();

        JsonNode abrir = receberComando(FILA_EXECUCAO, "execucao.abrir", osId);
        assertThat(abrir.get("versao").asInt()).isEqualTo(1);
        assertThat(UUID.fromString(abrir.get("id").asString())).isNotNull();
        assertThat(Instant.parse(abrir.get("ocorridoEm").asString())).isBefore(Instant.now().plusSeconds(1));
        assertThat(abrir.get("dados").get("veiculoId").asLong()).isEqualTo(2);
        assertThat(abrir.get("dados").get("relatoCliente").asString()).isEqualTo("Freio ruim");
        assertThat(abrir.get("dados").get("servicos").get(0).get("valorUnitario").isNumber()).isTrue();
        assertThat(abrir.get("dados").get("insumos").get(0).get("insumoId").asString()).isEqualTo("ins-1");

        publicar(EventoSaga.DIAGNOSTICO_INICIADO, osId, "{}");
        aguardarStatus(osId, Status.EM_DIAGNOSTICO);
        publicar(EventoSaga.DIAGNOSTICO_CONCLUIDO, osId, ITENS);
        assertThat(receberComando(FILA_EXECUCAO, "execucao.reservar-insumos", osId).get("dados").isEmpty()).isTrue();
        publicar(EventoSaga.INSUMOS_RESERVADOS, osId, "{}");

        JsonNode orcamento = receberComando(FILA_PAGAMENTO, "pagamento.gerar-orcamento", osId).get("dados");
        assertThat(orcamento.get("cliente").toString())
                .contains("\"id\":1", "\"nome\":\"José\"", "\"email\":\"jose@email.com\"");
        assertThat(orcamento.get("servicos").get(0).get("nome").asString()).isEqualTo("Troca de pastilhas");
        assertThat(orcamento.get("insumos").get(0).get("quantidade").asInt()).isEqualTo(2);
        assertThat(Duration.between(Instant.now(), Instant.parse(orcamento.get("expiraEm").asString())))
                .isBetween(Duration.ofMinutes(23 * 60 + 59), Duration.ofHours(24));

        publicar(EventoSaga.ORCAMENTO_ENVIADO, osId, ORCAMENTO);
        aguardarStatus(osId, Status.AGUARDANDO_PAGAMENTO);
        OrdemServico aguardando = atendimento.buscarPorId(osId);
        assertThat(aguardando.getLinkPagamento()).isEqualTo("https://pagamento/1");
        assertThat(aguardando.getOrcamento().getPrecoTotal()).isEqualByComparingTo("361.00");
        assertThat(aguardando.getOrcamento().getServicos()).hasSize(1);
        assertThat(aguardando.getObservacoesDiagnostico()).isEqualTo("Pastilhas gastas");

        publicar(EventoSaga.PAGAMENTO_CONFIRMADO, osId, "{\"pagamentoId\":123,\"valor\":361.00}");
        receberComando(FILA_EXECUCAO, "execucao.liberar-reparo", osId);
        aguardarStatus(osId, Status.EM_EXECUCAO);
        publicar(EventoSaga.REPARO_CONCLUIDO, osId, "{}");
        aguardarStatus(osId, Status.FINALIZADA);

        assertThat(estado(osId)).isEqualTo("CONCLUIDA");
        assertThat(atendimento.buscarPorId(osId).getHistoricoDeEventos()).extracting("novoStatus").containsExactly(
                Status.EM_DIAGNOSTICO, Status.AGUARDANDO_PAGAMENTO, Status.EM_EXECUCAO, Status.FINALIZADA);
        ArgumentCaptor<SimpleMailMessage> email = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(email.capture());
        assertThat(email.getValue().getTo()).containsExactly("jose@email.com");
    }

    @Test
    void deveCancelarPorFaltaDeInsumoEAvisarOAdministradorSemDependerDoSmtp() {
        doThrow(new MailSendException("SMTP fora")).when(mailSender).send(any(SimpleMailMessage.class));
        String osId = abrirAte(EventoSaga.DIAGNOSTICO_CONCLUIDO);

        processar(EventoSaga.INSUMOS_INSUFICIENTES, osId, """
                {"faltantes":[{"insumoId":"ins-9","nome":"Pastilha","solicitado":2,"disponivel":1}]}""");
        assertThat(atendimento.buscarPorId(osId).getStatus()).isEqualTo(Status.EM_DIAGNOSTICO);
        processar(EventoSaga.EXECUCAO_CANCELADA, osId, "{}");

        assertCancelada(osId, MotivoCancelamento.INSUMO_INSUFICIENTE);
        assertThat(comandos(osId)).containsExactly("execucao.abrir", "execucao.reservar-insumos", "execucao.cancelar");
        assertThat(ultimoComando(osId)).contains("\"motivo\":\"INSUMO_INSUFICIENTE\"");
        ArgumentCaptor<SimpleMailMessage> email = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(5000)).send(email.capture());
        assertThat(email.getValue().getTo()).containsExactly("admin@oficina.com");
        assertThat(email.getValue().getText()).isEqualTo("Repor: Pastilha (solicitado: 2, disponível: 1)");
    }

    @Test
    void naoDeveEsperarOEnvioDoEmailParaConcluirOEvento() throws Exception {
        CountDownLatch smtp = new CountDownLatch(1);
        doAnswer(invocacao -> {
            smtp.await();
            return null;
        }).when(mailSender).send(any(SimpleMailMessage.class));
        String osId = abrirAte(EventoSaga.PAGAMENTO_CONFIRMADO);

        processar(EventoSaga.REPARO_CONCLUIDO, osId, "{}");

        assertThat(estado(osId)).isEqualTo("CONCLUIDA");
        smtp.countDown();
    }

    @Test
    void deveCompensarARecusaEBloquearASegundaRecusa() {
        String osId = abrirAte(EventoSaga.ORCAMENTO_ENVIADO);

        assertThat(saga.recusarOrcamento(osId).getStatus()).isEqualTo(Status.AGUARDANDO_PAGAMENTO);
        assertThatThrownBy(() -> saga.recusarOrcamento(osId)).isInstanceOf(RecusaIndisponivelException.class);
        processar(EventoSaga.COBRANCA_CANCELADA, osId, "{}");
        processar(EventoSaga.EXECUCAO_CANCELADA, osId, "{}");

        assertCancelada(osId, MotivoCancelamento.ORCAMENTO_RECUSADO);
        assertThat(comandos(osId)).endsWith("pagamento.cancelar-cobranca", "execucao.cancelar");
    }

    @Test
    void deveEstornarQuandoOClientePagouAntesDaRecusa() {
        String osId = abrirAte(EventoSaga.ORCAMENTO_ENVIADO);
        saga.recusarOrcamento(osId);

        processar(EventoSaga.PAGAMENTO_CONFIRMADO, osId, "{\"pagamentoId\":\"p1\"}");
        processar(EventoSaga.PAGAMENTO_ESTORNADO, osId, "{\"pagamentoId\":\"p1\"}");
        processar(EventoSaga.EXECUCAO_CANCELADA, osId, "{}");

        assertCancelada(osId, MotivoCancelamento.ORCAMENTO_RECUSADO);
        assertThat(comandos(osId)).endsWith(
                "pagamento.cancelar-cobranca", "pagamento.estornar-pagamento", "execucao.cancelar");
    }

    @Test
    void deveExpirarOPagamentoOuSeguirParaOReparoSeOClientePagouATempo() {
        String expirada = abrirAte(EventoSaga.ORCAMENTO_ENVIADO);
        String paga = abrirAte(EventoSaga.ORCAMENTO_ENVIADO);
        vencerPrazo(expirada);
        vencerPrazo(paga);

        processar(EventoSaga.COBRANCA_CANCELADA, expirada, "{}");
        processar(EventoSaga.EXECUCAO_CANCELADA, expirada, "{}");
        processar(EventoSaga.PAGAMENTO_CONFIRMADO, paga, "{\"pagamentoId\":\"p1\"}");

        assertCancelada(expirada, MotivoCancelamento.PAGAMENTO_EXPIRADO);
        assertThat(estado(paga)).isEqualTo("REPARO");
        assertThat(atendimento.buscarPorId(paga).getStatus()).isEqualTo(Status.EM_EXECUCAO);
    }

    @Test
    void deveEstornarPagamentoTardioSemAlterarACanceladaNemContarDuasVezes() {
        String osId = abrirAte(EventoSaga.ORCAMENTO_ENVIADO);
        vencerPrazo(osId);
        processar(EventoSaga.COBRANCA_CANCELADA, osId, "{}");
        processar(EventoSaga.EXECUCAO_CANCELADA, osId, "{}");
        double compensadas = compensadas(MotivoCancelamento.PAGAMENTO_EXPIRADO);

        processar(EventoSaga.PAGAMENTO_CONFIRMADO, osId, "{\"pagamentoId\":\"p1\"}");
        assertThat(ultimoComando(osId)).contains("pagamento.estornar-pagamento");
        processar(EventoSaga.PAGAMENTO_ESTORNADO, osId, "{\"pagamentoId\":\"p1\"}");

        assertCancelada(osId, MotivoCancelamento.PAGAMENTO_EXPIRADO);
        assertThat(compensadas(MotivoCancelamento.PAGAMENTO_EXPIRADO)).isEqualTo(compensadas);
    }

    @Test
    void deveEstornarAposFalhaNoReparoEFalharACompensacaoSeOEstornoFalhar() {
        String estornada = abrirAte(EventoSaga.PAGAMENTO_CONFIRMADO);
        processar(EventoSaga.REPARO_FALHOU, estornada, "{\"motivo\":\"Bloco trincado\"}");
        assertThat(atendimento.buscarPorId(estornada).getStatus()).isEqualTo(Status.EM_EXECUCAO);
        processar(EventoSaga.PAGAMENTO_ESTORNADO, estornada, "{\"pagamentoId\":\"p1\"}");
        processar(EventoSaga.EXECUCAO_CANCELADA, estornada, "{}");
        assertCancelada(estornada, MotivoCancelamento.FALHA_REPARO);

        double falhas = metricas.get("saga.compensacao.falhas").counter().count();
        String semEstorno = abrirAte(EventoSaga.PAGAMENTO_CONFIRMADO);
        processar(EventoSaga.REPARO_FALHOU, semEstorno, "{\"motivo\":\"Bloco trincado\"}");
        processar(EventoSaga.ESTORNO_FALHOU, semEstorno, "{\"pagamentoId\":\"p1\",\"motivo\":\"saldo\"}");

        assertThat(estado(semEstorno)).isEqualTo("FALHA_COMPENSACAO");
        assertThat(metricas.get("saga.compensacao.falhas").counter().count()).isEqualTo(falhas + 1);
    }

    @Test
    void deveReenviarACobrancaECancelarSeElaNuncaResponder() {
        String osId = abrirAte(EventoSaga.INSUMOS_RESERVADOS);

        for (int i = 0; i < 4; i++) {
            vencerPrazo(osId);
        }

        assertThat(estado(osId)).isEqualTo("CANCELANDO_COBRANCA");
        assertThat(comandos(osId)).endsWith("pagamento.gerar-orcamento", "pagamento.gerar-orcamento",
                "pagamento.gerar-orcamento", "pagamento.gerar-orcamento", "pagamento.cancelar-cobranca");
        List<String> prazos = jdbc.queryForList(
                "select distinct conteudo::json -> 'dados' ->> 'expiraEm' from outbox where os_id = ? and tipo = ?",
                String.class, osId, "pagamento.gerar-orcamento");
        assertThat(prazos).hasSize(1);
        processar(EventoSaga.COBRANCA_CANCELADA, osId, "{}");
        processar(EventoSaga.EXECUCAO_CANCELADA, osId, "{}");
        assertCancelada(osId, MotivoCancelamento.FALHA_COBRANCA);
    }

    @Test
    void deveDescartarEventoDuplicadoForaDeOrdemOuDeOsDesconhecida() {
        String osId = abrirAte(EventoSaga.DIAGNOSTICO_CONCLUIDO);
        EventoParticipanteCommand reservados = evento(EventoSaga.INSUMOS_RESERVADOS, osId, "{}");
        EventoParticipanteCommand foraDeOrdem = evento(EventoSaga.REPARO_CONCLUIDO, osId, "{}");

        saga.processarEvento(foraDeOrdem);
        assertThat(estado(osId)).isEqualTo("RESERVANDO_INSUMOS");
        saga.processarEvento(reservados);
        List<String> comandos = comandos(osId);
        saga.processarEvento(reservados);
        processar(EventoSaga.INSUMOS_RESERVADOS, osId, "{}");
        processar(EventoSaga.PAGAMENTO_CONFIRMADO, UUID.randomUUID().toString(), "{}");

        assertThat(estado(osId)).isEqualTo("GERANDO_ORCAMENTO");
        assertThat(comandos(osId)).isEqualTo(comandos);
    }

    @Test
    void deveAceitarDiagnosticoConcluidoMesmoSeOInicioNaoFoiProcessado() {
        String osId = atendimento.iniciarAtendimento(1L, 2L, "Barulho", null, null).getId();

        processar(EventoSaga.DIAGNOSTICO_CONCLUIDO, osId, ITENS);

        assertThat(atendimento.buscarPorId(osId).getStatus()).isEqualTo(Status.EM_DIAGNOSTICO);
        assertThat(estado(osId)).isEqualTo("RESERVANDO_INSUMOS");
    }

    @Test
    void deveAplicarUmaUnicaVezEventosSimultaneosDaMesmaOs() throws Exception {
        String osId = abrirAte(EventoSaga.ORCAMENTO_ENVIADO);
        List<Runnable> concorrentes = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            concorrentes.add(() -> processar(EventoSaga.PAGAMENTO_CONFIRMADO, osId, "{\"pagamentoId\":\"p1\"}"));
            concorrentes.add(() -> processar(EventoSaga.PAGAMENTO_RECUSADO, osId, "{\"pagamentoId\":\"p0\"}"));
        }

        executarJuntos(concorrentes);

        List<String> comandos = comandos(osId);
        assertThat(estado(osId)).isIn("REPARO", "ESTORNANDO");
        assertThat(comandos.stream().filter("execucao.liberar-reparo"::equals).count()
                + comandos.stream().filter("pagamento.estornar-pagamento"::equals).count()).isEqualTo(1);
    }

    @Test
    void duasReplicasDevemReenviarOComandoUmaVezSo() throws Exception {
        String osId = abrirAte(EventoSaga.DIAGNOSTICO_CONCLUIDO);
        jdbc.update("update saga set prazo = now() - interval '1 second' where os_id = ?", osId);

        executarJuntos(List.of(saga::verificarPrazos, saga::verificarPrazos, saga::verificarPrazos));

        assertThat(comandos(osId)).containsExactly(
                "execucao.abrir", "execucao.reservar-insumos", "execucao.reservar-insumos");
    }

    @Test
    void deveManterNoOutboxSemBloquearOutrasOrdensQuandoAFilaNaoExiste() throws Exception {
        String semFila = abrirAte(EventoSaga.DIAGNOSTICO_CONCLUIDO);
        aguardarPublicacao(semFila, 2);
        admin.deleteQueue(FILA_PAGAMENTO);
        processar(EventoSaga.INSUMOS_RESERVADOS, semFila, "{}");
        processar(EventoSaga.ORCAMENTO_FALHOU, semFila, "{\"motivo\":\"indisponível\"}");
        String outra = abrirAte(EventoSaga.DIAGNOSTICO_CONCLUIDO);

        aguardarPublicacao(outra, 2);
        assertThat(publicadas(semFila)).isEqualTo(2);
        admin.purgeQueue(FILA_EXECUCAO);

        declararFila(FILA_PAGAMENTO, "mecanica.comandos", "pagamento.#");
        executarJuntos(List.of(publicadorOutbox::publicarPendentes, publicadorOutbox::publicarPendentes));

        receberComando(FILA_PAGAMENTO, "pagamento.gerar-orcamento", semFila);
        receberComando(FILA_EXECUCAO, "execucao.cancelar", semFila);
        aguardarPublicacao(semFila, 4);
        assertThat(rabbit.receive(FILA_PAGAMENTO, 300)).isNull();
        assertThat(rabbit.receive(FILA_EXECUCAO, 300)).isNull();
    }

    @Test
    void deveEnviarParaADlqMensagemIlegivelOuDeVersaoDesconhecida() {
        for (String corpo : List.of("isto não é JSON", "null", "{\"id\":\"1\"}",
                envelope("m-v2", "execucao.cancelada", "os-1", "{}").replace("\"versao\":1", "\"versao\":2"))) {
            enviar("execucao.cancelada", corpo);

            Message morta = rabbit.receive(DLQ, LIMITE.toMillis());
            assertThat(morta).isNotNull();
            assertThat(new String(morta.getBody(), StandardCharsets.UTF_8)).isEqualTo(corpo);
        }
    }

    @Test
    void deveDescartarTipoDesconhecidoSemIrParaADlq() {
        enviar("execucao.novidade", envelope(UUID.randomUUID().toString(), "execucao.novidade", "os-1", "{}"));

        assertThat(rabbit.receive(DLQ, 1000)).isNull();
    }

    @Test
    void deveDesfazerTudoETentarDeNovoAntesDeEnviarParaADlq() {
        String osId = atendimento.iniciarAtendimento(1L, 2L, "Barulho", null, null).getId();
        String id = UUID.randomUUID().toString();
        String semQuantidade = """
                {"servicos":[{"servicoId":1,"nome":"A","valorUnitario":1},{"servicoId":1,"nome":"A","valorUnitario":1}]}""";

        enviar("execucao.diagnostico-concluido", envelope(id, "execucao.diagnostico-concluido", osId, semQuantidade));

        assertThat(rabbit.receive(DLQ, LIMITE.toMillis())).isNotNull();
        assertThat(estado(osId)).isEqualTo("DIAGNOSTICO");
        assertThat(atendimento.buscarPorId(osId).getStatus()).isEqualTo(Status.RECEBIDA);
        assertThat(contar("select count(*) from mensagem_processada where id = '" + id + "'")).isZero();
        assertThat(comandos(osId)).containsExactly("execucao.abrir");
    }

    @Test
    void devePropagarRequestIdDoEventoParaOComando() {
        String osId = abrirAte(EventoSaga.DIAGNOSTICO_CONCLUIDO);
        receberComando(FILA_EXECUCAO, "execucao.abrir", osId);
        receberComando(FILA_EXECUCAO, "execucao.reservar-insumos", osId);

        enviar("execucao.insumos-reservados",
                envelope(UUID.randomUUID().toString(), "execucao.insumos-reservados", osId, "{}"));

        Message comando = rabbit.receive(FILA_PAGAMENTO, LIMITE.toMillis());
        assertThat(comando.getMessageProperties().<String>getHeader("X-Request-ID")).isEqualTo("req-teste");
        assertThat(comando.getMessageProperties().getMessageId()).isNotBlank();
    }

    private String abrirAte(EventoSaga ultimo) {
        String osId = atendimento.iniciarAtendimento(1L, 2L, "Barulho", null, null).getId();
        for (EventoSaga evento : List.of(EventoSaga.DIAGNOSTICO_INICIADO, EventoSaga.DIAGNOSTICO_CONCLUIDO,
                EventoSaga.INSUMOS_RESERVADOS, EventoSaga.ORCAMENTO_ENVIADO, EventoSaga.PAGAMENTO_CONFIRMADO)) {
            processar(evento, osId, switch (evento) {
                case DIAGNOSTICO_CONCLUIDO -> ITENS;
                case ORCAMENTO_ENVIADO -> ORCAMENTO;
                case PAGAMENTO_CONFIRMADO -> "{\"pagamentoId\":\"p1\"}";
                default -> "{}";
            });
            if (evento == ultimo) {
                break;
            }
        }
        return osId;
    }

    private void processar(EventoSaga tipo, String osId, String dados) {
        saga.processarEvento(evento(tipo, osId, dados));
    }

    private EventoParticipanteCommand evento(EventoSaga tipo, String osId, String dados) {
        return new EventoParticipanteCommand(UUID.randomUUID().toString(), tipo, osId,
                json.readValue(dados, EventoParticipanteCommand.Dados.class));
    }

    private void vencerPrazo(String osId) {
        jdbc.update("update saga set prazo = now() - interval '1 second' where os_id = ?", osId);
        saga.verificarPrazos();
    }

    private void executarJuntos(List<Runnable> tarefas) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(tarefas.size())) {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<?>> futuros = new ArrayList<>();
            for (Runnable tarefa : tarefas) {
                futuros.add(executor.submit(() -> {
                    largada.await();
                    tarefa.run();
                    return null;
                }));
            }
            largada.countDown();
            for (Future<?> futuro : futuros) {
                futuro.get();
            }
        }
    }

    private void publicar(EventoSaga tipo, String osId, String dados) {
        enviar(tipo.getTipo(), envelope(UUID.randomUUID().toString(), tipo.getTipo(), osId, dados));
    }

    private void enviar(String rota, String corpo) {
        rabbit.send("mecanica.eventos", rota, MessageBuilder.withBody(corpo.getBytes(StandardCharsets.UTF_8))
                .setHeader("X-Request-ID", "req-teste").build());
    }

    private String envelope(String id, String tipo, String osId, String dados) {
        return "{\"id\":\"%s\",\"tipo\":\"%s\",\"versao\":1,\"osId\":\"%s\",\"ocorridoEm\":\"%s\",\"dados\":%s}"
                .formatted(id, tipo, osId, Instant.now(), dados);
    }

    private JsonNode receberComando(String fila, String tipo, String osId) {
        Message mensagem = rabbit.receive(fila, LIMITE.toMillis());
        assertThat(mensagem).as(tipo).isNotNull();
        assertThat(mensagem.getMessageProperties().getReceivedRoutingKey()).isEqualTo(tipo);
        JsonNode envelope = json.readTree(mensagem.getBody());
        assertThat(envelope.get("tipo").asString()).isEqualTo(tipo);
        assertThat(envelope.get("osId").asString()).isEqualTo(osId);
        return envelope;
    }

    private void aguardarStatus(String osId, Status status) {
        await().atMost(LIMITE).untilAsserted(() ->
                assertThat(atendimento.buscarPorId(osId).getStatus()).isEqualTo(status));
    }

    private void aguardarPublicacao(String osId, long quantidade) {
        await().atMost(LIMITE).until(() -> publicadas(osId) == quantidade);
    }

    private long publicadas(String osId) {
        return contar("select count(*) from outbox where publicada_em is not null and os_id = '" + osId + "'");
    }

    private void assertCancelada(String osId, MotivoCancelamento motivo) {
        assertThat(estado(osId)).isEqualTo("COMPENSADA");
        OrdemServico ordemServico = atendimento.buscarPorId(osId);
        assertThat(ordemServico.getStatus()).isEqualTo(Status.CANCELADA);
        assertThat(ordemServico.getMotivoCancelamento()).isEqualTo(motivo);
    }

    private String estado(String osId) {
        return jdbc.queryForObject("select estado from saga where os_id = ?", String.class, osId);
    }

    private List<String> comandos(String osId) {
        return jdbc.queryForList("select tipo from outbox where os_id = ? order by sequencia", String.class, osId);
    }

    private String ultimoComando(String osId) {
        return jdbc.queryForList("select conteudo from outbox where os_id = ? order by sequencia", String.class, osId).getLast();
    }

    private double compensadas(MotivoCancelamento motivo) {
        return metricas.get("saga.compensadas").tag("motivo", motivo.name()).counter().count();
    }

    private long contar(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private TemplateNotificacao template(CodigoTemplate codigo, String conteudo) {
        return TemplateNotificacao.builder().codigo(codigo.name()).conteudo(conteudo).build();
    }

    private void declararFila(String fila, String exchange, String rota) {
        admin.declareQueue(new Queue(fila));
        admin.declareBinding(new Binding(fila, Binding.DestinationType.QUEUE, exchange, rota, null));
    }
}
