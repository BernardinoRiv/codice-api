package com.codice.sra.dtos;

public record CambiarEstadoBecadoRequestDTO(Long idEstadoBeneficio, String motivo,
                                            Boolean recalcularCuotasPendientes) {}
