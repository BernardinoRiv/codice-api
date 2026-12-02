package com.codice.sra.repositories;

import com.codice.sra.models.Pago;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public interface RecaudacionRepository extends Repository<Pago, Long> {

    String VENTANILLA_APROBADA = """
            FROM pagos p
            JOIN puntos_recaudo pr ON pr.id_punto_recaudo = p.id_punto_recaudo
            JOIN estados_pago ep ON ep.id_estado_pago = p.id_estado_pago
            JOIN canales_pago cp ON cp.id_canal_pago = p.id_canal_pago
            JOIN metodos_pago mp ON mp.id_metodo_pago = p.id_metodo_pago
            LEFT JOIN usuarios u ON u.id_usuario = p.id_usuario_registro
            LEFT JOIN personas operador ON operador.id_persona = u.id_persona
            WHERE pr.id_sede = :idSede
              AND ep.estado_pago = 'APROBADO'
              AND cp.canal_pago = 'VENTANILLA'
              AND coalesce(p.referencia, '') NOT LIKE 'BECA-UMA-%'
              AND p.fecha_pago >= :inicio AND p.fecha_pago < :fin
            """;

    interface TotalPorMetodo {
        Long getIdOperador();
        String getOperador();
        String getMetodo();
        Long getOperaciones();
        BigDecimal getTotal();
    }

    interface Movimiento {
        Long getIdPago();
        Long getIdFactura();
        String getNumeroFactura();
        String getReferencia();
        String getFecha();
        String getMetodo();
        BigDecimal getTotal();
        String getConceptos();
    }

    @Query(value = """
            SELECT u.id_usuario AS "idOperador",
                   concat_ws(' ', operador.nombres, operador.apellidos) AS operador,
                   mp.metodo_pago AS metodo,
                   count(*) AS operaciones,
                   sum(p.monto_pagado) AS total
            """ + VENTANILLA_APROBADA + """
            GROUP BY u.id_usuario, operador.nombres, operador.apellidos, mp.metodo_pago
            ORDER BY u.id_usuario, mp.metodo_pago
            """, nativeQuery = true)
    List<TotalPorMetodo> resumir(@Param("idSede") Long idSede,
                                @Param("inicio") OffsetDateTime inicio,
                                @Param("fin") OffsetDateTime fin);

    @Query(value = """
            SELECT p.id_pago AS "idPago",
                   (SELECT f.id_factura FROM facturas f WHERE f.id_pago = p.id_pago) AS "idFactura",
                   (SELECT f.numero_factura FROM facturas f WHERE f.id_pago = p.id_pago) AS "numeroFactura",
                   p.referencia,
                   to_char(p.fecha_pago AT TIME ZONE 'America/El_Salvador', 'DD/MM/YYYY HH24:MI') AS fecha,
                   mp.metodo_pago AS metodo, p.monto_pagado AS total,
                   (SELECT string_agg(DISTINCT tc.tipo_cobro, ', ' ORDER BY tc.tipo_cobro)
                    FROM pagos_cargos pc
                    JOIN cargos_estudiante ce ON ce.id_cargo_estudiante = pc.id_cargo
                    JOIN conceptos_cobro cc ON cc.id_concepto_cobro = ce.id_concepto_cobro
                    JOIN tipos_cobro tc ON tc.id_tipo_cobro = cc.id_tipo_cobro
                    WHERE pc.id_pago = p.id_pago) AS conceptos
            """ + VENTANILLA_APROBADA + """
              AND p.id_usuario_registro = :idOperador
              AND (:metodo = '' OR mp.metodo_pago = :metodo)
              AND (strpos(lower(coalesce(p.referencia, '')), lower(:busqueda)) > 0
                   OR EXISTS (SELECT 1 FROM facturas f WHERE f.id_pago = p.id_pago
                              AND strpos(lower(f.numero_factura), lower(:busqueda)) > 0))
            ORDER BY p.fecha_pago DESC, p.id_pago DESC
            """, nativeQuery = true)
    Slice<Movimiento> listarMovimientos(@Param("idSede") Long idSede,
                                       @Param("idOperador") Long idOperador,
                                       @Param("inicio") OffsetDateTime inicio,
                                       @Param("fin") OffsetDateTime fin,
                                       @Param("metodo") String metodo,
                                       @Param("busqueda") String busqueda,
                                       Pageable pagina);
}