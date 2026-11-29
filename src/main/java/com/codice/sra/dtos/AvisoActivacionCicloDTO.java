package com.codice.sra.dtos;

import java.time.OffsetDateTime;

public record AvisoActivacionCicloDTO(
        Long idCiclo,
        String codigoCiclo,
        OffsetDateTime fechaActivacion,
        long diasRestantes,
        boolean vencida,
        boolean fueraDeFechaPermitida
) {}
