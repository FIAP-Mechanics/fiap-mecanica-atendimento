package com.fiap.mecanica.atendimento.exception;

public class ServicoInativoException extends ConflitoException {
    public ServicoInativoException(Long id) {
        super("Serviço inativo com ID: " + id);
    }
}
