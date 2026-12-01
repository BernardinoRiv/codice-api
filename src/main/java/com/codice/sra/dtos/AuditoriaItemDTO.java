package com.codice.sra.dtos;

import java.time.OffsetDateTime;

public record AuditoriaItemDTO(Long idAuditoria, Long idUsuario, String nombreUsuario, String correoUsuario,
                               String accion, String tabla, Long idRegistro, OffsetDateTime fechaHora,
                               String direccionIp, String descripcion) {}
