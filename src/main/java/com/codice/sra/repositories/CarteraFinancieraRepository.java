package com.codice.sra.repositories;

import com.codice.sra.models.Pago;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

public interface CarteraFinancieraRepository extends Repository<Pago, Long> {

    @Query(value = """
            WITH ciclos_disponibles AS (
                SELECT c.id_ciclo, c.codigo_ciclo, c.fecha_inicio, ec.estado_ciclo
                FROM ciclos c
                JOIN estados_ciclo ec USING (id_estado_ciclo)
            ),
            ciclo AS (
                SELECT * FROM ciclos_disponibles
                WHERE CAST(:ciclo AS bigint) IS NULL OR id_ciclo = :ciclo
                ORDER BY (estado_ciclo = 'ACTIVO') DESC, fecha_inicio DESC, id_ciclo DESC
                LIMIT 1
            ),
            matriculas_sede AS (
                SELECT m.id_matricula, m.id_estudiante, m.id_ciclo,
                       em.estado_matricula, car.nombre_carrera
                FROM matriculas m
                JOIN ciclo ci USING (id_ciclo)
                JOIN estados_matricula em USING (id_estado_matricula)
                JOIN estudiantes_carreras ec USING (id_estudiante_carrera)
                JOIN carreras_sedes cs USING (id_carrera_sede)
                JOIN carreras car USING (id_carrera)
                WHERE cs.id_sede = :sede AND em.estado_matricula <> 'CANCELADA'
            ),
            cargos AS (
                SELECT ce.id_cargo_estudiante, ms.id_estudiante, ms.nombre_carrera,
                       tc.tipo_cobro, ce.fecha_vencimiento, ce.monto_base, ce.monto_descuento,
                       ce.monto_recargo, ce.monto_total, b.beneficio,
                       CASE WHEN tc.tipo_cobro = 'Cuota Mensual Franja Becaria'
                            THEN GREATEST(COALESCE(regular.monto, ce.monto_base) - ce.monto_base, 0)
                            ELSE 0 END AS reduccion_tarifa
                FROM matriculas_sede ms
                JOIN cargos_estudiante ce USING (id_matricula)
                JOIN estados_cargo est USING (id_estado_cargo)
                JOIN conceptos_cobro cc USING (id_concepto_cobro)
                JOIN tipos_cobro tc USING (id_tipo_cobro)
                LEFT JOIN estudiantes_beneficios eb
                    ON eb.id_estudiante_beneficio = ce.id_estudiante_beneficio
                LEFT JOIN beneficios b USING (id_beneficio)
                LEFT JOIN LATERAL (
                    SELECT MAX(ref.monto_base) AS monto
                    FROM conceptos_cobro ref
                    JOIN tipos_cobro t USING (id_tipo_cobro)
                    WHERE ref.id_ciclo = ms.id_ciclo AND ref.activo
                      AND t.tipo_cobro = 'Cuota Mensual de Pregrado'
                ) regular ON true
                WHERE est.estado_cargo <> 'ANULADO'
            ),
            aplicaciones AS (
                SELECT pc.id_cargo,
                       SUM(pc.monto_aplicado) FILTER (
                           WHERE COALESCE(p.referencia, '') NOT LIKE 'BECA-UMA-%') AS cobrado,
                       SUM(pc.monto_aplicado) FILTER (
                           WHERE p.referencia LIKE 'BECA-UMA-%') AS beca_completa
                FROM cargos c
                JOIN pagos_cargos pc ON pc.id_cargo = c.id_cargo_estudiante
                JOIN pagos p USING (id_pago)
                JOIN estados_pago ep USING (id_estado_pago)
                WHERE ep.estado_pago = 'APROBADO'
                GROUP BY pc.id_cargo
            ),
            saldos AS (
                SELECT c.*, COALESCE(a.cobrado, 0) AS cobrado,
                       COALESCE(a.beca_completa, 0) AS beca_completa,
                       GREATEST(c.monto_total - COALESCE(a.cobrado, 0)
                           - COALESCE(a.beca_completa, 0), 0) AS pendiente,
                       CASE WHEN COALESCE(a.beca_completa, 0) > 0 THEN 'Beca completa'
                            WHEN c.tipo_cobro = 'Cuota Mensual Franja Becaria' THEN 'Franja Becaria'
                            ELSE COALESCE(c.beneficio, 'Otros descuentos') END AS tipo_beneficio
                FROM cargos c
                LEFT JOIN aplicaciones a ON a.id_cargo = c.id_cargo_estudiante
            ),
            mora_por_estudiante AS (
                SELECT id_estudiante, COUNT(*) AS cargos,
                       MIN(fecha_vencimiento) AS vencimiento, SUM(pendiente) AS saldo
                FROM saldos
                WHERE pendiente > 0 AND fecha_vencimiento < :hoy
                GROUP BY id_estudiante
            ),
            por_carrera AS (
                SELECT nombre_carrera AS nombre, SUM(cobrado) AS cobrado, SUM(pendiente) AS pendiente,
                       COALESCE(SUM(pendiente) FILTER (WHERE fecha_vencimiento < :hoy), 0) AS vencido
                FROM saldos GROUP BY nombre_carrera
            ),
            por_concepto AS (
                SELECT tipo_cobro AS nombre, SUM(cobrado) AS cobrado, SUM(pendiente) AS pendiente,
                       COALESCE(SUM(pendiente) FILTER (WHERE fecha_vencimiento < :hoy), 0) AS vencido
                FROM saldos GROUP BY tipo_cobro
            ),
            por_beneficio AS (
                SELECT tipo_beneficio AS nombre, COUNT(DISTINCT id_estudiante) AS estudiantes,
                       SUM(GREATEST(monto_descuento, beca_completa)) AS descuento,
                       SUM(reduccion_tarifa) AS reduccion, SUM(cobrado) AS cobrado, SUM(pendiente) AS pendiente
                FROM saldos
                WHERE monto_descuento > 0 OR reduccion_tarifa > 0 OR beca_completa > 0
                GROUP BY tipo_beneficio
            )
            SELECT json_build_object(
                'ciclo', (SELECT id_ciclo FROM ciclo),
                'fechaCorte', CAST(:hoy AS date),
                'ciclos', COALESCE((SELECT json_agg(json_build_object('id', id_ciclo, 'codigo', codigo_ciclo)
                    ORDER BY fecha_inicio DESC, id_ciclo DESC) FROM ciclos_disponibles), '[]'),
                'generado', COALESCE(SUM(monto_total), 0),
                'cobrado', COALESCE(SUM(cobrado), 0),
                'pendiente', COALESCE(SUM(pendiente), 0),
                'vencido', COALESCE(SUM(pendiente) FILTER (WHERE fecha_vencimiento < :hoy), 0),
                'vencimiento7', COALESCE(SUM(pendiente) FILTER (
                    WHERE fecha_vencimiento BETWEEN :hoy AND CAST(:hoy AS date) + 7), 0),
                'sinVencimiento', COALESCE(SUM(pendiente) FILTER (WHERE fecha_vencimiento IS NULL), 0),
                'mora30', COALESCE(SUM(pendiente) FILTER (
                    WHERE CAST(:hoy AS date) - fecha_vencimiento BETWEEN 1 AND 30), 0),
                'mora60', COALESCE(SUM(pendiente) FILTER (
                    WHERE CAST(:hoy AS date) - fecha_vencimiento BETWEEN 31 AND 60), 0),
                'moraMayor60', COALESCE(SUM(pendiente) FILTER (
                    WHERE CAST(:hoy AS date) - fecha_vencimiento > 60), 0),
                'estudiantesEnMora', (SELECT COUNT(*) FROM mora_por_estudiante),
                'detalleMora', COALESCE((
                    SELECT json_agg(json_build_object(
                        'id', mora.id_estudiante,
                        'carnet', e.carnet,
                        'nombre', concat_ws(' ', p.nombres, p.apellidos),
                        'cargos', mora.cargos,
                        'vencimiento', mora.vencimiento,
                        'diasAtraso', CAST(:hoy AS date) - mora.vencimiento,
                        'saldo', mora.saldo
                    ) ORDER BY mora.saldo DESC, mora.vencimiento, mora.id_estudiante)
                    FROM mora_por_estudiante mora
                    JOIN estudiantes e USING (id_estudiante)
                    JOIN personas p USING (id_persona)
                ), '[]'),
                'matriculasPendientes', (SELECT COUNT(*) FROM matriculas_sede
                    WHERE estado_matricula = 'PENDIENTE_PAGO'),
                'recargos', COALESCE(SUM(monto_recargo), 0),
                'descuento', COALESCE(SUM(GREATEST(monto_descuento, beca_completa)), 0),
                'reduccion', COALESCE(SUM(reduccion_tarifa), 0),
                'carreras', COALESCE((SELECT json_agg(pc ORDER BY vencido DESC, nombre) FROM por_carrera pc), '[]'),
                'conceptos', COALESCE((SELECT json_agg(pc ORDER BY vencido DESC, nombre) FROM por_concepto pc), '[]'),
                'beneficios', COALESCE((SELECT json_agg(pb ORDER BY descuento + reduccion DESC, nombre)
                    FROM por_beneficio pb), '[]')
            )::text FROM saldos
            """, nativeQuery = true)
    String resumen(@Param("sede") Long sede, @Param("ciclo") Long ciclo, @Param("hoy") LocalDate hoy);
}