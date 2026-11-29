package com.codice.sra.dtos;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public record ProgramarActivacionCicloRequestDTO(
        @NotNull(message = "La fecha y hora de activación son obligatorias.")
        LocalDateTime fechaActivacion
) {}