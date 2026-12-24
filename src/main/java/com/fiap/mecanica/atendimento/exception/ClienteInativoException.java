package com.fiap.mecanica.atendimento.exception;

public class ClienteInativoException extends ConflitoException {
    public ClienteInativoException(Long id) {
        super("Cliente inativo com ID: " + id);
    }
}
