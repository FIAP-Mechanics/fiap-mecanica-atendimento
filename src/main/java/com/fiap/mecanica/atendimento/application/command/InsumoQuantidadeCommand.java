package com.fiap.mecanica.atendimento.application.command;

public record InsumoQuantidadeCommand(
        String insumo,
        Integer quantidade
) {
}
