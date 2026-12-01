package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record BecadoResumenDTO(Long idEstudianteBeneficio, Long idEstudiante, String carnet,
        String nombreCompleto, String correoInstitucional, Long idCarrera, String carrera,
        Long idSede, String sede, Long idBeneficio, String beneficio, BigDecimal porcentaje,
        BigDecimal monto, BigDecimal cumMinimo, BigDecimal cumActual, String estadoCumplimiento,
        Long idEstadoBeneficio, String estadoBeneficio, LocalDateTime fechaAsignacion,
        LocalDate fechaVencimiento, String aprobadoPor, BigDecimal subsidioCiclo,
        int cuotasPendientes, BigDecimal saldoPendienteCiclo) {}
