package com.fiap.mecanica.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

final class Api {

    static final String CADASTRO = env("CADASTRO_URL", "http://localhost:8081");
    static final String PAGAMENTO = env("PAGAMENTO_URL", "http://localhost:8082");
    static final String EXECUCAO = env("EXECUCAO_URL", "http://localhost:8083");
    static final String ATENDIMENTO = env("ATENDIMENTO_URL", "http://localhost:8086");
    static final String MERCADO_PAGO = env("MERCADOPAGO_URL", "http://localhost:8090");
    static final String EMAIL = env("MAILPIT_URL", "http://localhost:8025");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private Api() {
    }

    record Resposta(int status, JsonNode corpo) {
        JsonNode ok() {
            if (status / 100 != 2) throw new AssertionError("HTTP " + status + ": " + corpo);
            return corpo;
        }
    }

    static Resposta chamar(String metodo, String url, String token, Object corpo) {
        try {
            HttpRequest.Builder requisicao = HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "application/json")
                    .method(metodo, corpo == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(corpo)));
            if (token != null) requisicao.header("Authorization", "Bearer " + token);
            HttpResponse<String> resposta = HTTP.send(requisicao.build(), HttpResponse.BodyHandlers.ofString());
            return new Resposta(resposta.statusCode(),
                    resposta.body().isBlank() ? JSON.nullNode() : JSON.readTree(resposta.body()));
        } catch (IOException e) {
            throw new AssertionError(metodo + " " + url + " falhou: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    static String login(String email, String senha) {
        return chamar("POST", CADASTRO + "/auth/login", null, Map.of("email", email, "senha", senha))
                .ok().get("access_token").asText();
    }

    // Emite o mesmo token que a Lambda de CPF entrega ao cliente; ela não faz parte desta stack.
    static String tokenDeCliente(long clienteId) {
        long agora = Instant.now().getEpochSecond();
        try {
            String conteudo = base64(JSON.writeValueAsBytes(Map.of("alg", "HS256", "typ", "JWT"))) + "."
                    + base64(JSON.writeValueAsBytes(Map.of(
                    "iss", env("JWT_ISSUER", "http://localhost:8086"), "sub", String.valueOf(clienteId),
                    "cliente_id", clienteId, "roles", new String[]{"CLIENTE"}, "iat", agora, "exp", agora + 3600)));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(env("JWT_SECRET", "0123456789abcdef0123456789abcdef")
                    .getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return conteudo + "." + base64(mac.doFinal(conteudo.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String base64(byte[] dados) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(dados);
    }

    private static String env(String nome, String padrao) {
        return System.getenv().getOrDefault(nome, padrao);
    }
}
