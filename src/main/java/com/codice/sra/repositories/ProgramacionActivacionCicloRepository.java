package com.codice.sra.repositories;

import com.codice.sra.models.ProgramacionActivacionCiclo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProgramacionActivacionCicloRepository
        extends JpaRepository<ProgramacionActivacionCiclo, Long> {

    Optional<ProgramacionActivacionCiclo> findByCiclo_IdCiclo(Long idCiclo);

    Optional<ProgramacionActivacionCiclo>
    findFirstByEstadoAndCiclo_EstadoCiclo_EstadoCicloOrderByFechaActivacionAscIdProgramacionAsc(
            ProgramacionActivacionCiclo.Estado estado, String estadoCiclo);

    @Query("""
            SELECT p.ciclo.idCiclo
            FROM ProgramacionActivacionCiclo p
            WHERE p.estado = :estado
              AND p.ciclo.estadoCiclo.estadoCiclo = 'PLANIFICADO'
              AND p.fechaRecordatorioEnviado IS NULL
              AND p.fechaRecordatorio <= :ahora
              AND p.fechaActivacion > :ahora
            ORDER BY p.fechaRecordatorio
            """)
    List<Long> buscarCiclosConRecordatorioPendiente(
            @Param("estado") ProgramacionActivacionCiclo.Estado estado,
            @Param("ahora") OffsetDateTime ahora);

    interface ActivacionPendiente {
        Long getIdCiclo();
        OffsetDateTime getFechaRegistro();
    }

    @Query("""
            SELECT p.ciclo.idCiclo AS idCiclo, p.fechaRegistro AS fechaRegistro
            FROM ProgramacionActivacionCiclo p
            WHERE p.estado = :estado
              AND p.fechaActivacion <= :ahora
            ORDER BY p.fechaActivacion, p.idProgramacion
            """)
    List<ActivacionPendiente> buscarActivacionesPendientes(
            @Param("estado") ProgramacionActivacionCiclo.Estado estado,
            @Param("ahora") OffsetDateTime ahora);

}
