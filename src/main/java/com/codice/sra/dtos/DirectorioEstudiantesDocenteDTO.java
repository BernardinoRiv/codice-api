package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.util.List;

public record DirectorioEstudiantesDocenteDTO(List<Grupo> grupos, List<Estudiante> estudiantes) {
    public record Grupo(Long idGrupo, String codigoMateria, String nombreMateria, String codigoGrupo, int totalInscritos) {}
    public record Estudiante(Long idInscripcion, Long idEstudiante, String carnet, String nombres, String apellidos,
                             String nombreCompleto, String correoInstitucional, String carrera, Long idGrupo,
                             String codigoMateria, String nombreMateria, String codigoGrupo, BigDecimal promedioActual,
                             BigDecimal porcentajeAsistencia, int inasistencias, int totalSesiones, String estadoAcademico) {}
}
