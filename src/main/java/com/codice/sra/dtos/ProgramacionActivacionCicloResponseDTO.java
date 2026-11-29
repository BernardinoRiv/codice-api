package com.codice.sra.dtos;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

public record ProgramacionActivacionCicloResponseDTO(
        LocalDate primeraFechaValida,
        LocalDateTime fechaSugerida,
        boolean activacionManualDisponiblePorFecha,
        OffsetDateTime fechaProgramada,
        String estadoProgramacion
) {}