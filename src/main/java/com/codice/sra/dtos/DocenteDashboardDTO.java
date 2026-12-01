package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

public record DocenteDashboardDTO(Kpis kpis, List<ClaseHoy> clasesHoy,
                                  List<AlertaEstudiante> alertasEstudiantes,
                                  List<ResumenGrupo> resumenGrupos) {
    public record Kpis(int clasesHoy, int evaluacionesActivas, int totalEstudiantesActivos,
                       int alumnosEnRiesgoNota, int alumnosEnRiesgoAsistencia) {}
    public record ClaseHoy(Long idGrupo, String codigoMateria, String nombreMateria, String codigoGrupo,
                           LocalTime horaInicio, LocalTime horaFin, String aula, int totalInscritos, boolean enCurso) {}
    public record AlertaEstudiante(Long idInscripcion, Long idEstudiante, String carnet, String nombreCompleto,
                                   Long idGrupo, String codigoMateria, String nombreMateria, String codigoGrupo,
                                   BigDecimal promedioActual, BigDecimal porcentajeAsistencia, int inasistencias,
                                   int totalSesiones, String nivelRiesgo, List<String> motivosAlerta) {}
    public record HorarioResumen(String dia, LocalTime horaInicio, LocalTime horaFin, String aula) {}
    public record ResumenGrupo(Long idGrupo, String codigoMateria, String nombreMateria, String codigoGrupo,
                               int totalInscritos, BigDecimal promedioGrupo, BigDecimal porcentajeAsistenciaGrupo,
                               int cantidadEnRiesgo, List<HorarioResumen> horarios) {}
}
