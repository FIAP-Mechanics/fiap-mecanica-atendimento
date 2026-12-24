# language: pt
Funcionalidade: Ordem de serviço, da abertura à entrega
  A oficina só executa o reparo depois do pagamento, e qualquer falha no caminho desfaz o que já foi feito.

  Contexto:
    Dado um cliente com veículo cadastrado
    E um serviço de 150.00 no catálogo
    E um insumo de 45.90 com 5 unidades em estoque

  Cenário: Orçamento pago, reparo concluído e veículo entregue
    Quando o atendente abre uma ordem de serviço
    E o mecânico registra o diagnóstico com 1 serviço e 2 insumos
    Então a ordem de serviço fica "AGUARDANDO_PAGAMENTO"
    E o orçamento enviado ao cliente por e-mail totaliza 241.80
    E o estoque do insumo tem 3 unidades
    Quando o cliente paga o orçamento
    Então a ordem de serviço fica "EM_EXECUCAO"
    Quando o mecânico conclui o reparo
    Então a ordem de serviço fica "FINALIZADA"
    Quando o atendente entrega o veículo
    Então a ordem de serviço fica "ENTREGUE"
    E o histórico tem os status "EM_DIAGNOSTICO, AGUARDANDO_PAGAMENTO, EM_EXECUCAO, FINALIZADA, ENTREGUE"
    E o estoque do insumo tem 3 unidades

  Cenário: Pagamento confirmado mesmo sem o aviso do Mercado Pago
    Dada uma ordem de serviço aguardando o pagamento de 1 serviço e 1 insumo
    Quando o cliente paga o orçamento e o aviso do Mercado Pago se perde
    Então a ordem de serviço fica "EM_EXECUCAO"

  Cenário: Falta de insumo cancela a ordem sem cobrar
    Quando o atendente abre uma ordem de serviço
    E o mecânico registra o diagnóstico com 1 serviço e 6 insumos
    Então a ordem de serviço é cancelada por "INSUMO_INSUFICIENTE"
    E nenhuma cobrança foi gerada
    E o estoque do insumo tem 5 unidades

  Cenário: Cliente recusa o orçamento e os insumos voltam ao estoque
    Dada uma ordem de serviço aguardando o pagamento de 1 serviço e 2 insumos
    Quando o cliente recusa o orçamento
    Então a ordem de serviço é cancelada por "ORCAMENTO_RECUSADO"
    E o estoque do insumo tem 5 unidades

  Cenário: Cartão recusado cancela a ordem e os insumos voltam ao estoque
    Dada uma ordem de serviço aguardando o pagamento de 1 serviço e 2 insumos
    Quando o pagamento do cliente é recusado
    Então a ordem de serviço é cancelada por "PAGAMENTO_RECUSADO"
    E o estoque do insumo tem 5 unidades

  @prazo-curto
  Cenário: Prazo vencido sem pagamento
    Dada uma ordem de serviço aguardando o pagamento de 1 serviço e 2 insumos
    Quando o prazo de pagamento vence
    Então a ordem de serviço é cancelada por "PAGAMENTO_EXPIRADO"
    E o estoque do insumo tem 5 unidades

  Cenário: Falha no reparo estorna o pagamento e não devolve os insumos
    Dada uma ordem de serviço aguardando o pagamento de 1 serviço e 2 insumos
    E o cliente paga o orçamento
    E a ordem de serviço fica "EM_EXECUCAO"
    Quando o mecânico registra falha no reparo
    Então a ordem de serviço é cancelada por "FALHA_REPARO"
    E o pagamento foi estornado por inteiro
    E o estoque do insumo tem 3 unidades

  Cenário: Falha ao gerar a cobrança libera os insumos
    Dado que o Mercado Pago recusa a próxima cobrança
    Quando o atendente abre uma ordem de serviço
    E o mecânico registra o diagnóstico com 1 serviço e 2 insumos
    Então a ordem de serviço é cancelada por "FALHA_COBRANCA"
    E o estoque do insumo tem 5 unidades
