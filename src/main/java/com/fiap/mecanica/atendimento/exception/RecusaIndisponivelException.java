package com.fiap.mecanica.atendimento.exception;

public class RecusaIndisponivelException extends ConflitoException {
    public RecusaIndisponivelException() {
        super("O orçamento só pode ser recusado enquanto a ordem de serviço aguarda o pagamento.");
    }
}
