package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.util.List;

public record BecadoDetalleDTO(Long idEstudianteBeneficio, Long idEstudiante, String carnet,
        String nombreCompleto, String correoInstitucional, Long idCarrera, String carrera,
        Long idSede, String sede, Long idBeneficio, String beneficio, BigDecimal porcentaje,
        BigDecimal monto, BigDecimal cumMinimo, BigDecimal cumActual, String estadoCumplimiento,
        Long idEstadoBeneficio, String estadoBeneficio, java.time.LocalDateTime fechaAsignacion,
        java.time.LocalDate fechaVencimiento, String aprobadoPor, BigDecimal subsidioCiclo,
        int cuotasPendientes, BigDecimal saldoPendienteCiclo, List<CicloResumen> historialCiclos,
        List<CargoCiclo> cargosCicloActual) {
    public record CicloResumen(String codigoCiclo, int materiasCursadas, BigDecimal uvAprobadas,
                               BigDecimal promedioCiclo) {}
    public record CargoCiclo(String concepto, Integer numeroCuota, BigDecimal montoBase,
                             BigDecimal montoDescuento, BigDecimal montoTotal, String estadoCargo) {}
}
