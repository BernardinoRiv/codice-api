package com.codice.sra.dtos;

public record AsignarBeneficioBecadoRequestDTO(String carnet, Long idBeneficio, String observacion,
                                              Boolean aplicarACuotasPendientes) {}
