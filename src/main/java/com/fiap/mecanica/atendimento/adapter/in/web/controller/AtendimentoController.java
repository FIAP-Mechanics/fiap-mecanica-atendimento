package com.fiap.mecanica.atendimento.adapter.in.web.controller;

import com.fiap.mecanica.atendimento.adapter.in.web.presenter.AtendimentoPresenter;
import com.fiap.mecanica.atendimento.adapter.in.web.request.IniciarAtendimentoRequest;
import com.fiap.mecanica.atendimento.adapter.in.web.security.AcessoOrdemServico;
import com.fiap.mecanica.atendimento.adapter.in.web.response.OrdemServicoDto;
import com.fiap.mecanica.atendimento.adapter.in.web.response.StatusOrdemServicoDto;
import com.fiap.mecanica.atendimento.adapter.in.web.response.TempoMedioExecucaoServicoDto;
import com.fiap.mecanica.atendimento.application.command.InsumoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.command.ServicoQuantidadeCommand;
import com.fiap.mecanica.atendimento.application.port.in.AtendimentoUseCase;
import com.fiap.mecanica.atendimento.application.port.in.SagaUseCase;
import com.fiap.mecanica.atendimento.domain.OrdemServico;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.annotation.Secured;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@AllArgsConstructor
@RestController
@RequestMapping("/atendimento")
@Tag(name = "Atendimento", description = "Operações de gerenciamento de ordens de serviço")
public class AtendimentoController {

    private final AtendimentoUseCase atendimentoUseCase;
    private final SagaUseCase sagaUseCase;

    @Operation(summary = "Iniciar atendimento", description = "Inicia um atendimento criando uma nova ordem de serviço para o cliente e veículo informados, e inicia a saga")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Atendimento iniciado com sucesso",
                    content = @Content(schema = @Schema(implementation = OrdemServicoDto.class))),
            @ApiResponse(responseCode = "400", description = "Dados inválidos", content = @Content),
            @ApiResponse(responseCode = "404", description = "Cliente, veículo, serviço ou insumo não encontrado", content = @Content),
            @ApiResponse(responseCode = "409", description = "Cliente, veículo, serviço ou insumo inativo", content = @Content)
    })
    @PostMapping("/iniciar")
    @Secured("ROLE_ATENDENTE")
    public OrdemServicoDto iniciarAtendimento(@Valid @RequestBody IniciarAtendimentoRequest request) {
        return AtendimentoPresenter.toDto(atendimentoUseCase.iniciarAtendimento(
                request.cliente(), request.veiculo(), request.relatoCliente(),
                toServicoCommands(request.servicos()), toInsumoCommands(request.insumos())));
    }

    @Operation(summary = "Buscar ordem de serviço", description = "Retorna os dados completos de uma ordem de serviço pelo seu ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ordem de serviço encontrada",
                    content = @Content(schema = @Schema(implementation = OrdemServicoDto.class))),
            @ApiResponse(responseCode = "404", description = "Ordem de serviço não encontrada", content = @Content)
    })
    @GetMapping("/{id}")
    public OrdemServicoDto buscarPorId(
            @Parameter(description = "ID da ordem de serviço", example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String id,
            Authentication authentication) {
        OrdemServico ordemServico = atendimentoUseCase.buscarPorId(id);
        AcessoOrdemServico.validarAcesso(ordemServico, authentication);
        return AtendimentoPresenter.toDto(ordemServico);
    }

    @Operation(summary = "Consultar status da ordem de serviço", description = "Retorna apenas o status atual de uma ordem de serviço pelo seu ID")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Status retornado com sucesso",
                    content = @Content(schema = @Schema(implementation = StatusOrdemServicoDto.class))),
            @ApiResponse(responseCode = "404", description = "Ordem de serviço não encontrada", content = @Content)
    })
    @GetMapping("/{id}/status")
    public StatusOrdemServicoDto consultarStatus(
            @Parameter(description = "ID da ordem de serviço", example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String id,
            Authentication authentication) {
        OrdemServico ordemServico = atendimentoUseCase.buscarPorId(id);
        AcessoOrdemServico.validarAcesso(ordemServico, authentication);
        return AtendimentoPresenter.toStatusDto(ordemServico);
    }

    @Operation(summary = "Listar minhas ordens de serviço", description = "Retorna as ordens de serviço do cliente identificado pelo token obtido em POST /auth/cpf, da mais recente para a mais antiga")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lista retornada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Token ausente ou inválido", content = @Content),
            @ApiResponse(responseCode = "403", description = "Token sem perfil de cliente", content = @Content)
    })
    @Secured("ROLE_CLIENTE")
    @GetMapping("/cliente/minhas")
    public List<OrdemServicoDto> listarMinhas(Authentication authentication) {
        return atendimentoUseCase.listarAtendimentosDoCliente(AcessoOrdemServico.clienteIdDe(authentication)).stream()
                .map(AtendimentoPresenter::toDto)
                .toList();
    }

    @Operation(summary = "Lista atendimentos em aberto", description = "Retorna todas as ordens de serviço que não estão entregues ou canceladas")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lista retornada com sucesso")
    })
    @Secured({"ROLE_ATENDENTE", "ROLE_MECANICO"})
    @GetMapping("/abertos")
    public List<OrdemServicoDto> listarAbertos() {
        return atendimentoUseCase.listarAtendimentosEmAberto().stream()
                .map(AtendimentoPresenter::toDto)
                .toList();
    }

    @Operation(summary = "Monitorar tempo medio de execucao dos servicos",
            description = "Retorna o tempo medio entre os status EM_EXECUCAO e FINALIZADA agrupado por servico")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Indicadores retornados com sucesso")
    })
    @Secured("ROLE_ADMIN")
    @GetMapping("/relatorios/tempo-medio-servicos")
    public List<TempoMedioExecucaoServicoDto> listarTempoMedioExecucaoServicos() {
        return atendimentoUseCase.listarTempoMedioExecucaoServicos().stream()
                .map(AtendimentoPresenter::toDto)
                .toList();
    }

    @Operation(summary = "Recusar orçamento", description = "Cliente dono da ordem de serviço ou atendente recusa o orçamento. A cobrança e a execução são canceladas de forma assíncrona; o status muda para CANCELADA ao fim")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Recusa aceita",
                    content = @Content(schema = @Schema(implementation = OrdemServicoDto.class))),
            @ApiResponse(responseCode = "404", description = "Ordem de serviço não encontrada", content = @Content),
            @ApiResponse(responseCode = "409", description = "Ordem de serviço não está aguardando pagamento", content = @Content)
    })
    @PostMapping("/{id}/recusar-orcamento")
    @Secured({"ROLE_CLIENTE", "ROLE_ATENDENTE"})
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OrdemServicoDto recusarOrcamento(
            @Parameter(description = "ID da ordem de serviço", example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String id,
            Authentication authentication) {
        AcessoOrdemServico.validarAcesso(atendimentoUseCase.buscarPorId(id), authentication);
        return AtendimentoPresenter.toDto(sagaUseCase.recusarOrcamento(id));
    }

    @Operation(summary = "Entregar veículo/ordem de serviço", description = "Altera o status da ordem de serviço para ENTREGUE, indicando que o veículo foi retirado pelo cliente")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ordem de serviço entregue com sucesso",
                    content = @Content(schema = @Schema(implementation = OrdemServicoDto.class))),
            @ApiResponse(responseCode = "409", description = "Status incorreto para entrega", content = @Content),
            @ApiResponse(responseCode = "404", description = "Ordem de serviço não encontrada", content = @Content)
    })
    @PostMapping("/{id}/entregar")
    @Secured("ROLE_ATENDENTE")
    public OrdemServicoDto entregarOrdemServico(
            @Parameter(description = "ID da ordem de serviço", example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String id) {
        return AtendimentoPresenter.toDto(atendimentoUseCase.entregarVeiculo(id));
    }

    private List<ServicoQuantidadeCommand> toServicoCommands(List<IniciarAtendimentoRequest.ServicoQuantidade> servicos) {
        if (servicos == null) {
            return null;
        }
        return servicos.stream()
                .map(sq -> new ServicoQuantidadeCommand(sq.servico(), sq.quantidade()))
                .toList();
    }

    private List<InsumoQuantidadeCommand> toInsumoCommands(List<IniciarAtendimentoRequest.InsumoQuantidade> insumos) {
        if (insumos == null) {
            return null;
        }
        return insumos.stream()
                .map(iq -> new InsumoQuantidadeCommand(iq.insumo(), iq.quantidade()))
                .toList();
    }
}
