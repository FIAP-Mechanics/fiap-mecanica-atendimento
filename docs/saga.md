# Saga da ordem de serviço

Uma ordem de serviço (OS) atravessa três bancos: o do Atendimento, o do Pagamento e o da Execução. Não há transação única entre
eles. A saga divide o trabalho em transações locais e, quando uma etapa falha, desfaz as anteriores com compensações.

Há uma saga por OS, identificada pelo `osId`. O estado fica na tabela `saga`, no PostgreSQL deste serviço.

## Por que orquestrada

Na coreografia, cada serviço reage aos eventos dos outros e ninguém conhece o fluxo inteiro. Na orquestração, um serviço
comanda os demais. Escolhemos a orquestração, com o Atendimento no comando, por estes motivos:

- **A OS já é o centro do processo.** Status, histórico e motivo do cancelamento pertencem a ela, e derivam do estado da saga.
- **As compensações têm ordem e condição.** Um pagamento confirmado durante o cancelamento pode retomar o reparo ou gerar
  estorno, conforme o motivo. Essa decisão precisa de um lugar só.
- **Há prazos.** Expirar o pagamento e reenviar comandos exige alguém que saiba o que está pendente.
- **Pagamento e Execução ficam independentes.** Cada um conhece só os próprios comandos e eventos, não o outro serviço.
- **O fluxo é testável sem infraestrutura.** A máquina de estados é a classe `domain/saga/Saga.java`, sem Spring.

O custo é a dependência do orquestrador: com o Atendimento fora do ar, as sagas param. Elas não se perdem, porque o estado está no
banco e os eventos esperam na fila. O serviço também roda com mais de uma réplica.

## Estados

```mermaid
stateDiagram-v2
    [*] --> DIAGNOSTICO: OS aberta
    DIAGNOSTICO --> RESERVANDO_INSUMOS: diagnostico-concluido
    RESERVANDO_INSUMOS --> GERANDO_ORCAMENTO: insumos-reservados
    GERANDO_ORCAMENTO --> AGUARDANDO_PAGAMENTO: orcamento-enviado
    AGUARDANDO_PAGAMENTO --> REPARO: pagamento-confirmado
    REPARO --> CONCLUIDA: reparo-concluido
    CONCLUIDA --> [*]

    RESERVANDO_INSUMOS --> CANCELANDO_EXECUCAO: insumos-insuficientes ou sem resposta
    GERANDO_ORCAMENTO --> CANCELANDO_EXECUCAO: orcamento-falhou
    GERANDO_ORCAMENTO --> CANCELANDO_COBRANCA: sem resposta
    AGUARDANDO_PAGAMENTO --> CANCELANDO_COBRANCA: recusa, pagamento-recusado ou prazo
    REPARO --> ESTORNANDO: reparo-falhou

    CANCELANDO_COBRANCA --> CANCELANDO_EXECUCAO: cobranca-cancelada
    CANCELANDO_COBRANCA --> REPARO: pagamento-confirmado, se expirou
    CANCELANDO_COBRANCA --> ESTORNANDO: pagamento-confirmado, nos demais motivos
    ESTORNANDO --> CANCELANDO_EXECUCAO: pagamento-estornado
    CANCELANDO_EXECUCAO --> COMPENSADA: execucao.cancelada
    CANCELANDO_EXECUCAO --> ESTORNANDO: pagamento tardio
    COMPENSADA --> ESTORNANDO: pagamento tardio
    ESTORNANDO --> COMPENSADA: pagamento tardio estornado
    COMPENSADA --> [*]

    CANCELANDO_COBRANCA --> FALHA_COMPENSACAO: sem resposta
    ESTORNANDO --> FALHA_COMPENSACAO: estorno-falhou ou sem resposta
    CANCELANDO_EXECUCAO --> FALHA_COMPENSACAO: sem resposta
    FALHA_COMPENSACAO --> ESTORNANDO: pagamento tardio
```

Ao entrar em um estado, a saga grava o comando dele. "Sem resposta" significa que os reenvios se esgotaram.

| Estado | Comando | Status da OS ao entrar |
|---|---|---|
| `DIAGNOSTICO` | `execucao.abrir` | `RECEBIDA`; `EM_DIAGNOSTICO` com `execucao.diagnostico-iniciado` |
| `RESERVANDO_INSUMOS` | `execucao.reservar-insumos` | sem mudança |
| `GERANDO_ORCAMENTO` | `pagamento.gerar-orcamento` | sem mudança |
| `AGUARDANDO_PAGAMENTO` | nenhum | `AGUARDANDO_PAGAMENTO` |
| `REPARO` | `execucao.liberar-reparo` | `EM_EXECUCAO` |
| `CONCLUIDA` | nenhum | `FINALIZADA` |
| `CANCELANDO_COBRANCA` | `pagamento.cancelar-cobranca` | sem mudança |
| `ESTORNANDO` | `pagamento.estornar-pagamento` | sem mudança |
| `CANCELANDO_EXECUCAO` | `execucao.cancelar` | sem mudança |
| `COMPENSADA` | nenhum | `CANCELADA`, com `motivoCancelamento` |
| `FALHA_COMPENSACAO` | nenhum | sem mudança; exige tratamento manual |

## Sequência

Caminho feliz:

```mermaid
sequenceDiagram
    actor At as Atendente
    participant OS as Atendimento
    participant Ex as Execução
    participant Pg as Pagamento
    actor Cl as Cliente

    At->>OS: POST /atendimento/iniciar
    OS-->>Ex: execucao.abrir
    Ex-->>OS: execucao.diagnostico-iniciado
    Ex-->>OS: execucao.diagnostico-concluido
    OS-->>Ex: execucao.reservar-insumos
    Ex-->>OS: execucao.insumos-reservados
    OS-->>Pg: pagamento.gerar-orcamento
    Pg-->>OS: pagamento.orcamento-enviado
    Cl->>Pg: paga pelo link
    Pg-->>OS: pagamento.pagamento-confirmado
    OS-->>Ex: execucao.liberar-reparo
    Ex-->>OS: execucao.reparo-concluido
    OS->>Cl: e-mail RETIRAR_VEICULO
```

Falha no reparo, com estorno:

```mermaid
sequenceDiagram
    participant OS as Atendimento
    participant Ex as Execução
    participant Pg as Pagamento

    Ex-->>OS: execucao.reparo-falhou
    OS-->>Pg: pagamento.estornar-pagamento
    Pg-->>OS: pagamento.pagamento-estornado
    OS-->>Ex: execucao.cancelar
    Ex-->>OS: execucao.cancelada
    Note over OS: OS CANCELADA, motivo FALHA_REPARO
```

## Compensações

| Falha | Passos | Motivo |
|---|---|---|
| Falta de insumo | avisar o administrador → cancelar a execução | `INSUMO_INSUFICIENTE` |
| Reserva sem resposta | cancelar a execução, que devolve a reserva, se houver | `INSUMO_INSUFICIENTE` |
| Cobrança não gerada | cancelar a execução | `FALHA_COBRANCA` |
| Cobrança sem resposta | cancelar a cobrança, que pode existir → cancelar a execução | `FALHA_COBRANCA` |
| Recusa do cliente ou do atendente | cancelar a cobrança → cancelar a execução | `ORCAMENTO_RECUSADO` |
| Pagamento recusado | cancelar a cobrança → cancelar a execução | `PAGAMENTO_RECUSADO` |
| Prazo de pagamento vencido | cancelar a cobrança → cancelar a execução | `PAGAMENTO_EXPIRADO` |
| Falha no reparo | estornar o pagamento → cancelar a execução | `FALHA_REPARO` |

A OS só muda para `CANCELADA` depois do último passo.

**Corrida entre pagar e cancelar.** Se `pagamento.pagamento-confirmado` chega durante o cancelamento da cobrança, a saga segue para
o reparo quando o motivo é expiração, porque o cliente ainda quer o serviço. Nos demais motivos, estorna e mantém o motivo.
Depois do cancelamento, qualquer pagamento novo é estornado. O `pagamentoId` já estornado fica gravado, para que um aviso
repetido não gere outro estorno.

**Prazos.** Uma verificação periódica (`SAGA_VERIFICACAO_INTERVALO`) procura prazos vencidos:

- nas etapas automáticas, reenvia o comando a cada `SAGA_PRAZO_ETAPA`, até `SAGA_MAX_REENVIOS` vezes, e depois compensa;
- no pagamento, cancela a cobrança depois de `SAGA_PRAZO_PAGAMENTO`, contado a partir do envio de `pagamento.gerar-orcamento`;
- diagnóstico e reparo dependem de pessoas e não têm prazo.

**Falha na compensação.** Gera log de erro e incrementa a métrica `saga.compensacao.falhas`. Depois de corrigir a causa, a saga é
retomada devolvendo-a à etapa que falhou; a verificação de prazos reenvia o comando:

```sql
update saga set estado = 'CANCELANDO_EXECUCAO', reenvios = 0, prazo = now() where os_id = '<osId>';
```

## Garantias de entrega

- **Atomicidade.** Estado da saga, status da OS, identificador da mensagem recebida e comando a enviar são gravados na mesma
  transação. Se algo falhar, nada muda, e a mensagem é processada de novo.
- **Outbox.** O comando é gravado na tabela `outbox` e publicado em seguida. Só é marcado como publicado depois da confirmação do
  broker e se alguma fila o recebeu. Com o broker fora do ar ou sem a fila do destinatário, ele espera.
- **Pelo menos uma vez.** Uma queda entre a confirmação e a gravação repete a publicação, com o mesmo `id`. Os participantes
  precisam ser idempotentes.
- **Ordem por OS.** Uma mensagem não entregue segura as seguintes da mesma OS, mas não as das outras.
- **Eventos sem efeito.** Evento duplicado, fora de ordem ou de OS desconhecida é registrado em log e descartado.
- **Concorrência.** Cada operação trava a linha da saga (`select for update`). Eventos simultâneos da mesma OS são processados um de
  cada vez, em qualquer réplica. Quem verifica os prazos confere de novo o vencimento depois de obter a trava.
- **Uma réplica publica por vez**, por meio de uma trava consultiva do PostgreSQL.
- **Falhas de processamento.** São 5 tentativas com espera crescente; depois, a mensagem vai para `atendimento.eventos.dlq`. Mensagem
  ilegível ou de versão desconhecida vai direto para lá.
- **E-mails.** São enviados depois do commit, em outra thread. Uma falha gera log e métrica, sem nova tentativa.

Limites conhecidos: as tabelas `outbox` e `mensagem_processada` não têm limpeza automática, e comandos disparados por prazo saem sem
`traceparent` e `X-Request-ID`, porque não nascem de uma requisição.
