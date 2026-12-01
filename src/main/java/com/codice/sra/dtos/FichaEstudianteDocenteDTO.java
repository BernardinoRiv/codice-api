package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record FichaEstudianteDocenteDTO(Estudiante estudiante, Grupo grupo, Resumen resumen,
                                        List<Periodo> periodos, List<Asistencia> historialAsistencia) {
    public record Estudiante(Long idEstudiante, Long idInscripcion, String carnet, String nombreCompleto,
                             String correoInstitucional, String carrera, String estadoInscripcion) {}
    public record Grupo(Long idGrupo, String codigoMateria, String nombreMateria, String codigoGrupo, String codigoCiclo) {}
    public record Resumen(BigDecimal promedioActual, BigDecimal notaMinimaAprobacion, BigDecimal porcentajeAsistencia,
                          int totalSesiones, int asistidas, int tardanzas, int justificadas, int inasistencias,
                          String estadoAsistencia, String tendencia) {}
    public record Periodo(int periodo, BigDecimal porcentajePeriodo, BigDecimal notaLaboratorio,
                          BigDecimal notaParcial, BigDecimal promedioPeriodo, String estadoPeriodo) {}
    public record Asistencia(LocalDate fecha, String estado, String observacion) {}
}
