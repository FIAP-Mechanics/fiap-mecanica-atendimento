# fiap-mecanica-atendimento

Microsserviço de ordens de serviço da oficina mecânica (o "OS Service" do enunciado). Abre e acompanha as ordens, guarda status e
histórico, avisa o cliente por e-mail e orquestra a saga com os serviços de Execução e Pagamento.

## Tecnologias

Java 21, Spring Boot 4, PostgreSQL 16, RabbitMQ 4, OpenTelemetry, JUnit 5, Testcontainers, ArchUnit, JaCoCo, Docker e GitHub Actions.

## APIs

| Rota | Acesso |
|---|---|
| `POST /atendimento/iniciar` | `ATENDENTE` |
| `GET /atendimento/{id}` e `GET /atendimento/{id}/status` | cliente dono da OS ou funcionário |
| `GET /atendimento/cliente/minhas` | `CLIENTE` |
| `GET /atendimento/abertos` | `ATENDENTE` e `MECANICO` |
| `POST /atendimento/{id}/recusar-orcamento` | cliente dono da OS ou `ATENDENTE` |
| `POST /atendimento/{id}/entregar` | `ATENDENTE` |
| `GET /atendimento/relatorios/tempo-medio-servicos` | `ADMIN` |
| `/templates` | `ADMIN` |

`ADMIN` também tem as permissões de `ATENDENTE` e `MECANICO`. O token vem do `POST /auth/login` do
[Cadastro](https://github.com/FIAP-Mechanics/fiap-mecanica-cadastro) ou, para clientes, da
[Lambda de autenticação por CPF](https://github.com/FIAP-Mechanics/fiap-mecanica-lambda).

O Swagger fica em `http://localhost:8086/swagger-ui.html`.

## Arquitetura

```mermaid
flowchart LR
    Cliente([Cliente e funcionários]) -->|REST| OS[Atendimento]
    OS --> DB[(PostgreSQL)]
    OS -->|REST: cliente, veículo e serviço| Cad[Cadastro]
    OS -->|REST: insumo| Ex[Execução]
    OS -->|mecanica.comandos| MQ{{RabbitMQ}}
    MQ -->|mecanica.eventos| OS
    MQ <--> Ex
    MQ <--> Pg[Pagamento]
    OS -->|SMTP| Mail[E-mail]
```

Clean Architecture/Hexagonal em `com.fiap.mecanica.atendimento`, com as regras de dependência verificadas por ArchUnit:

- `domain`: ordem de serviço e máquina de estados da saga (`domain/saga`), sem framework;
- `application`: casos de uso e portas de entrada e saída;
- `adapter`: controllers, consumidor e publicador RabbitMQ, persistência JPA, clientes REST, e-mail e métricas;
- `infrastructure`: configuração do Spring.

A estratégia da saga, os diagramas, as compensações e as garantias de entrega estão em [`docs/saga.md`](docs/saga.md).

## Mensagens

| Direção | Exchange ou fila | Tipos |
|---|---|---|
| Envia | exchange `mecanica.comandos` | `execucao.abrir`, `execucao.reservar-insumos`, `execucao.liberar-reparo`, `execucao.cancelar`, `pagamento.gerar-orcamento`, `pagamento.cancelar-cobranca`, `pagamento.estornar-pagamento` |
| Recebe | fila `atendimento.eventos`, ligada a `mecanica.eventos` | todos os eventos `execucao.*` e `pagamento.*` |
| Erros | fila `atendimento.eventos.dlq` | mensagens ilegíveis ou que falharam em todas as tentativas |

## Execução local

```bash
docker compose up -d --build
```

Sobe a aplicação (8086), o PostgreSQL (5437) e o RabbitMQ (painel em `http://localhost:15676`, usuário e senha `mecanica`). Para abrir
uma OS, o Cadastro precisa estar em `localhost:8081`; se houver insumos no pedido, a Execução precisa estar em `localhost:8083`.

O `compose.yaml` não publica a porta 5672. Para rodar pelo Maven ou pela IDE, use um RabbitMQ acessível em `RABBITMQ_HOST`.

| Variável | Descrição | Padrão |
|---|---|---|
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Conexão com o PostgreSQL | `localhost:5437/mecanica_atendimento` |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` | Conexão com o RabbitMQ | `localhost`, `5672`, `mecanica`, `mecanica` |
| `CADASTRO_SERVICE_URL`, `EXECUCAO_SERVICE_URL` | Serviços consultados por REST | `http://localhost:8081`, `http://localhost:8083` |
| `JWT_SECRET` | Segredo HS256, com no mínimo 32 bytes, igual em todos os serviços | valor de desenvolvimento |
| `JWT_ISSUER`, `JWT_EXPIRATION_SECONDS` | Emissor e validade do token interno | `http://localhost:8086`, `3600` |
| `SAGA_PRAZO_PAGAMENTO` | Prazo para o cliente pagar | `24h` |
| `SAGA_PRAZO_ETAPA`, `SAGA_MAX_REENVIOS` | Espera e reenvios nas etapas automáticas | `5m`, `3` |
| `SAGA_VERIFICACAO_INTERVALO`, `OUTBOX_INTERVALO` | Intervalos da verificação de prazos e da publicação | `10s`, `1s` |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS_ENABLE` | Servidor SMTP | Gmail, 587 |
| `NOTIFICACAO_EMAIL_REMETENTE`, `NOTIFICACAO_EMAIL_ADMIN` | Remetente e destinatário dos avisos internos; `skip` desativa | `skip` |
| `OBSERVABILITY_EXPORT_ENABLED`, `OTLP_ENDPOINT`, `NEW_RELIC_LICENSE_KEY`, `DEPLOYMENT_ENVIRONMENT` | Envio de métricas e traces | desativado |

Os e-mails usam os templates `RETIRAR_VEICULO`, `VEICULO_RETIRADO` e `REPOSICAO_ESTOQUE` (que recebe a lista de insumos em `%s`),
cadastrados em `/templates`. Sem o template, o envio falha com log e métrica, sem afetar a OS.

## Métricas

`os.criadas`, `os.transicoes`, `os.status.duracao`, `notificacao.falhas`, `saga.iniciadas`, `saga.concluidas`, `saga.compensadas` (por
`motivo`), `saga.compensacao.falhas` e `saga.duracao` (por `resultado`).

## Kubernetes e deploy

Os manifests ficam em [`k8s/`](k8s), com overlays `local`, `homologacao` e `producao`. A plataforma compartilhada (Kong, RabbitMQ,
bancos e secrets) está em [`fiap-mecanica-k8s-infra`](https://github.com/FIAP-Mechanics/fiap-mecanica-k8s-infra), que também
sobe a stack completa em um cluster local com `scripts/kind-local.sh`.

- `ci.yml`: em todo PR, build, testes, cobertura mínima, análise no SonarQube Cloud (se `SONAR_TOKEN` existir) e build da imagem.
- `deploy.yml`: push em `homologacao` ou `main` testa, publica a imagem no GHCR e faz o deploy no EKS do ambiente correspondente.

## Testes

```bash
./mvnw verify
```

Precisa de Docker, porque os testes de integração sobem PostgreSQL e RabbitMQ com Testcontainers. O build falha com menos de 80% de
cobertura de linhas ou de branches. Cobertura medida: 97,5% de linhas e 91,1% de branches. O relatório fica em `target/site/jacoco/index.html`.

### BDD entre os quatro serviços

O projeto [`e2e/`](e2e) descreve em Gherkin o fluxo completo da OS e sete variações, com as compensações da saga
([cenários](e2e/src/test/resources/features/ordem-de-servico.feature)). Ele roda contra os quatro serviços reais, com o Mercado Pago
simulado, e espera os repositórios clonados lado a lado:

```bash
docker compose -f e2e/compose.yaml up -d --build --wait
./mvnw -f e2e/pom.xml test
docker compose -f e2e/compose.yaml down -v
```

O relatório fica em `e2e/target/cucumber.html`. No GitHub, roda em todo PR pelo workflow `e2e.yml`.
