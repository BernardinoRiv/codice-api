package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.util.List;

public record GestionBecadosResponseDTO(Kpis kpis, List<BecadoResumenDTO> becados) {
    public record Kpis(long totalActivos, long totalFranjaBecaria, long totalOtrosBeneficios,
                       long alertasCumBajo, BigDecimal subsidioTotalCiclo) {}
}
