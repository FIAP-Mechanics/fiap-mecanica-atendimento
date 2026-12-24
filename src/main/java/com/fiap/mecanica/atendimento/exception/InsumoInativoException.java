package com.fiap.mecanica.atendimento.exception;

public class InsumoInativoException extends ConflitoException {
    public InsumoInativoException(String id) {
        super("Insumo inativo com ID: " + id);
    }
}
