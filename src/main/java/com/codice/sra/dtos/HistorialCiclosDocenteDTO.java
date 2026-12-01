package com.codice.sra.dtos;

import java.math.BigDecimal;
import java.util.List;

public record HistorialCiclosDocenteDTO(List<Ciclo> ciclos) {
    public record Ciclo(Long idCiclo, String codigoCiclo, int anio, int numeroCiclo, List<Grupo> grupos) {}
    public record Grupo(Long idGrupo, String codigoMateria, String nombreMateria, String codigoGrupo,
                        int totalInscritos, int aprobados, int reprobados, int retirados,
                        BigDecimal promedioGrupo, BigDecimal porcentajeAsistenciaGrupo) {}
}
