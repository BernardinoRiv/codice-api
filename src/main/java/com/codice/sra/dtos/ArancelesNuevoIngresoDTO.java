package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.util.List;

public record ArancelesNuevoIngresoDTO(Long idCiclo, String codigoCiclo, Long idCarreraSede,
                                       String carrera, String nivelAcademico, Integer tipoBeca,
                                       Long idBeneficio, String beneficio, BigDecimal porcentajeBeneficio,
                                       BigDecimal montoBeneficio, BigDecimal matricula,
                                       BigDecimal descuentoMatricula, BigDecimal matriculaNeta,
                                       BigDecimal cuotaMensualBase, BigDecimal descuentoCuota,
                                       BigDecimal cuotaNeta, int numeroCuotas, BigDecimal totalCiclo,
                                       BigDecimal pagoInicial, List<Cargo> cargos) {
    public record Cargo(Long idTipoCobro, String concepto, int numeroCuota, BigDecimal montoBase,
                        BigDecimal montoDescuento, BigDecimal montoTotal) {}
}
