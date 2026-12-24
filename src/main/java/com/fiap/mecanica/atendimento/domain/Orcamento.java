package com.fiap.mecanica.atendimento.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Orcamento {

    private Long id;

    private OrdemServico ordemServico;

    @Builder.Default
    @ToString.Exclude
    private List<OrdemServicoServico> servicos = new ArrayList<>();

    @Builder.Default
    @ToString.Exclude
    private List<OrdemServicoInsumo> insumos = new ArrayList<>();

    private BigDecimal precoTotal;

    public void limparItens() {
        servicos.clear();
        insumos.clear();
    }

    public void adicionarServico(Long servicoId, String nomeServico, BigDecimal valorUnitario, Integer quantidade) {
        this.servicos.stream()
                .filter(s -> s.getServicoId().equals(servicoId))
                .findFirst()
                .ifPresentOrElse(
                        itemExistente -> itemExistente.setQuantidade(itemExistente.getQuantidade() + quantidade),
                        () -> {
                            OrdemServicoServico novoItem = OrdemServicoServico.builder()
                                    .orcamento(this)
                                    .servicoId(servicoId)
                                    .nomeServico(nomeServico)
                                    .valorUnitario(valorUnitario)
                                    .quantidade(quantidade)
                                    .build();
                            this.servicos.add(novoItem);
                        }
                );
    }

    public void adicionarInsumo(String insumoId, String nomeInsumo, BigDecimal precoUnitario, Integer quantidade) {
        this.insumos.stream()
                .filter(i -> i.getInsumoId().equals(insumoId))
                .findFirst()
                .ifPresentOrElse(
                        itemExistente -> itemExistente.setQuantidade(itemExistente.getQuantidade() + quantidade),
                        () -> {
                            OrdemServicoInsumo novoItem = OrdemServicoInsumo.builder()
                                    .orcamento(this)
                                    .insumoId(insumoId)
                                    .nomeInsumo(nomeInsumo)
                                    .precoUnitario(precoUnitario)
                                    .quantidade(quantidade)
                                    .build();
                            this.insumos.add(novoItem);
                        }
                );
    }
}
