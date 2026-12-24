package com.fiap.mecanica.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import io.cucumber.java.pt.Dada;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OrdemDeServicoPassos {

    private static final String SENHA = "senha-e2e";
    private static final Duration ESPERA = Duration.ofSeconds(60);

    private static String admin;
    private static String atendente;
    private static String mecanico;

    private long clienteId;
    private long veiculoId;
    private long servicoId;
    private String emailCliente;
    private String insumoId;
    private String osId;

    @Dado("um cliente com veículo cadastrado")
    public void clienteComVeiculo() {
        prepararFuncionarios();
        emailCliente = "cliente-" + UUID.randomUUID() + "@e2e.local";
        clienteId = Api.chamar("POST", Api.CADASTRO + "/cliente", atendente, Map.of(
                "nome", "Cliente E2E", "documento", cpfAleatorio(), "email", emailCliente, "telefone", "31999999999",
                "endereco", Map.of("cep", "30000-000", "estado", "MG", "cidade", "Belo Horizonte",
                        "bairro", "Centro", "rua", "Rua A", "numero", "1"))).ok().get("id").asLong();
        String placa = "EEE" + ThreadLocalRandom.current().nextInt(1000, 10000);
        veiculoId = Api.chamar("POST", Api.CADASTRO + "/veiculos", atendente, Map.of(
                "marca", "Fiat", "modelo", "Uno", "placa", placa, "ano", 2020)).ok().get("id").asLong();
    }

    @E("um serviço de {bigdecimal} no catálogo")
    public void servicoNoCatalogo(BigDecimal valor) {
        servicoId = Api.chamar("POST", Api.CADASTRO + "/servicos", atendente, Map.of(
                "nome", "Troca de óleo", "descricao", "Teste", "valor", valor)).ok().get("id").asLong();
    }

    @E("um insumo de {bigdecimal} com {int} unidades em estoque")
    public void insumoEmEstoque(BigDecimal preco, int quantidade) {
        insumoId = Api.chamar("POST", Api.EXECUCAO + "/estoque", admin, Map.of(
                "insumo", Map.of("nome", "Filtro " + UUID.randomUUID(), "precoUnitario", preco),
                "quantidade", quantidade)).ok().get("insumo").get("id").asText();
    }

    @Dado("que o Mercado Pago recusa a próxima cobrança")
    public void mercadoPagoRecusaCobranca() {
        Api.chamar("POST", Api.MERCADO_PAGO + "/simulador/falhar-preferencia", null, null).ok();
    }

    @Dada("uma ordem de serviço aguardando o pagamento de {int} serviço(s) e {int} insumo(s)")
    public void ordemAguardandoPagamento(int servicos, int insumos) {
        abrirOrdem();
        registrarDiagnostico(servicos, insumos);
        ordemFica("AGUARDANDO_PAGAMENTO");
    }

    @Quando("o atendente abre uma ordem de serviço")
    public void abrirOrdem() {
        osId = Api.chamar("POST", Api.ATENDIMENTO + "/atendimento/iniciar", atendente, Map.of(
                "cliente", clienteId, "veiculo", veiculoId, "relatoCliente", "Barulho no motor"))
                .ok().get("id").asText();
        assertEquals("RECEBIDA", ordem().get("status").asText());
    }

    @E("o mecânico registra o diagnóstico com {int} serviço(s) e {int} insumo(s)")
    public void registrarDiagnostico(int servicos, int insumos) {
        ate("a ordem chegar à fila da oficina", () ->
                Api.chamar("GET", Api.EXECUCAO + "/execucoes/" + osId, mecanico, null).status() == 200);
        Api.chamar("PATCH", execucao("/diagnostico/iniciar"), mecanico, null).ok();
        ordemFica("EM_DIAGNOSTICO");
        Api.chamar("POST", execucao("/diagnostico"), mecanico, Map.of(
                "servicos", List.of(Map.of("servico", servicoId, "quantidade", servicos)),
                "insumos", List.of(Map.of("insumo", insumoId, "quantidade", insumos)),
                "observacoes", "Filtro vencido")).ok();
    }

    @E("o cliente paga o orçamento")
    public void clientePaga() {
        pagar("status=approved");
    }

    @Quando("o cliente paga o orçamento e o aviso do Mercado Pago se perde")
    public void clientePagaSemWebhook() {
        pagar("status=approved&webhook=false");
    }

    @Quando("o pagamento do cliente é recusado")
    public void pagamentoRecusado() {
        pagar("status=rejected");
    }

    @Quando("o cliente recusa o orçamento")
    public void clienteRecusa() {
        Api.chamar("POST", Api.ATENDIMENTO + "/atendimento/" + osId + "/recusar-orcamento",
                Api.tokenDeCliente(clienteId), null).ok();
    }

    @Quando("o prazo de pagamento vence")
    public void prazoVence() {
        // O Compose usa um prazo curto (SAGA_PRAZO_PAGAMENTO); a espera acontece no passo que confere o cancelamento.
    }

    @Quando("o mecânico conclui o reparo")
    public void concluirReparo() {
        iniciarReparo();
        Api.chamar("POST", execucao("/reparo/concluir"), mecanico, null).ok();
    }

    @Quando("o mecânico registra falha no reparo")
    public void falharReparo() {
        iniciarReparo();
        Api.chamar("POST", execucao("/reparo/falhar"), mecanico, Map.of("motivo", "Bloco do motor trincado")).ok();
    }

    @Quando("o atendente entrega o veículo")
    public void entregar() {
        Api.chamar("POST", Api.ATENDIMENTO + "/atendimento/" + osId + "/entregar", atendente, null).ok();
    }

    @Entao("a ordem de serviço fica {string}")
    public void ordemFica(String status) {
        ate("a ordem ficar " + status, () -> status.equals(ordem().get("status").asText()));
    }

    @Entao("a ordem de serviço é cancelada por {string}")
    public void ordemCanceladaPor(String motivo) {
        ordemFica("CANCELADA");
        assertEquals(motivo, ordem().get("motivoCancelamento").asText());
    }

    @E("o orçamento enviado ao cliente por e-mail totaliza {bigdecimal}")
    public void orcamentoPorEmail(BigDecimal total) {
        JsonNode orcamento = Api.chamar("GET", Api.PAGAMENTO + "/orcamentos/" + osId,
                Api.tokenDeCliente(clienteId), null).ok();
        assertEquals(0, total.compareTo(orcamento.get("valorTotal").decimalValue()));
        ate("o e-mail do orçamento chegar", () -> StreamSupport.stream(
                        Api.chamar("GET", Api.EMAIL + "/api/v1/search?query=to:" + emailCliente, null, null)
                                .ok().get("messages").spliterator(), false)
                .map(m -> Api.chamar("GET", Api.EMAIL + "/api/v1/message/" + m.get("ID").asText(), null, null).ok())
                .anyMatch(m -> (m.get("Text").asText() + m.get("HTML").asText()).contains("/checkout/")));
    }

    @E("o estoque do insumo tem {long} unidades")
    public void estoqueTem(long quantidade) {
        assertEquals(quantidade, Api.chamar("GET", Api.EXECUCAO + "/estoque/" + insumoId, mecanico, null)
                .ok().get("quantidadeInsumo").asLong());
    }

    @E("nenhuma cobrança foi gerada")
    public void nenhumaCobranca() {
        assertEquals(404, Api.chamar("GET", Api.PAGAMENTO + "/orcamentos/" + osId, atendente, null).status());
    }

    @E("o pagamento foi estornado por inteiro")
    public void pagamentoEstornado() {
        JsonNode pagamentos = Api.chamar("GET", Api.MERCADO_PAGO + "/v1/payments/search?external_reference=" + osId,
                null, null).ok().get("results");
        assertEquals(1, pagamentos.size());
        assertEquals("refunded", pagamentos.get(0).get("status").asText());
        assertEquals(pagamentos.get(0).get("transaction_amount").decimalValue(),
                pagamentos.get(0).get("transaction_amount_refunded").decimalValue());
    }

    @E("o histórico tem os status {string}")
    public void historicoTem(String esperado) {
        List<String> historico = StreamSupport.stream(ordem().get("historicoDeEventos").spliterator(), false)
                .map(e -> e.get("status").asText()).toList();
        assertTrue(historico.containsAll(Arrays.asList(esperado.split(", "))), "Histórico: " + historico);
    }

    private void iniciarReparo() {
        ate("o reparo ser liberado", () ->
                Api.chamar("PATCH", execucao("/reparo/iniciar"), mecanico, null).status() / 100 == 2);
    }

    private void pagar(String parametros) {
        Api.chamar("POST", Api.MERCADO_PAGO + "/simulador/pagar/" + osId + "?" + parametros, null, null).ok();
    }

    private JsonNode ordem() {
        return Api.chamar("GET", Api.ATENDIMENTO + "/atendimento/" + osId, atendente, null).ok();
    }

    private String execucao(String acao) {
        return Api.EXECUCAO + "/execucoes/" + osId + acao;
    }

    private static void ate(String descricao, Supplier<Boolean> condicao) {
        Instant limite = Instant.now().plus(ESPERA);
        while (!condicao.get()) {
            if (Instant.now().isAfter(limite)) throw new AssertionError("Tempo esgotado esperando " + descricao);
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    private static void prepararFuncionarios() {
        if (admin != null) return;
        String novoAdmin = Api.login("admin@mecanica.com", "admin123");
        String sufixo = UUID.randomUUID() + "@e2e.local";
        for (String funcao : List.of("ATENDENTE", "MECANICO")) {
            Api.chamar("POST", Api.CADASTRO + "/funcionarios", novoAdmin, Map.of(
                    "email", funcao.toLowerCase() + "-" + sufixo, "nome", "E2E " + funcao, "senha", SENHA,
                    "funcao", funcao)).ok();
        }
        atendente = Api.login("atendente-" + sufixo, SENHA);
        mecanico = Api.login("mecanico-" + sufixo, SENHA);
        admin = novoAdmin;
    }

    private static String cpfAleatorio() {
        int[] d = new int[11];
        for (int i = 0; i < 9; i++) d[i] = ThreadLocalRandom.current().nextInt(i == 0 ? 1 : 0, 10);
        for (int n = 9; n < 11; n++) {
            int soma = 0;
            for (int i = 0; i < n; i++) soma += d[i] * (n + 1 - i);
            d[n] = soma * 10 % 11 % 10;
        }
        StringBuilder cpf = new StringBuilder();
        for (int digito : d) cpf.append(digito);
        return cpf.toString();
    }
}
