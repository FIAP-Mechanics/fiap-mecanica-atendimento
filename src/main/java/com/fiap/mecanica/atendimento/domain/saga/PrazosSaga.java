package com.fiap.mecanica.atendimento.domain.saga;

import java.time.Duration;

public record PrazosSaga(Duration pagamento, Duration etapa, int maxReenvios) {
}
