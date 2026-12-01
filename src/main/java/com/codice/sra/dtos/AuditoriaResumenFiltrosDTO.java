package com.codice.sra.dtos;

import java.util.List;

public record AuditoriaResumenFiltrosDTO(long eventosHoy, long eventosUsuarios, long eventosSistema,
                                         List<String> tablas, List<String> acciones, List<Usuario> usuarios) {
    public record Usuario(Long idUsuario, String nombreCompleto, String correoInstitucional) {}
}
