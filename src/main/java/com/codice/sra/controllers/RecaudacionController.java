package com.codice.sra.controllers;

import com.codice.sra.repositories.RecaudacionRepository;
import com.codice.sra.repositories.CarteraFinancieraRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.codice.sra.security.PermisosEmpleado;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/api/v1/finanzas/recaudacion-cajeros")
@PreAuthorize("hasRole('EMPLEADO')")
@RequiredArgsConstructor
public class RecaudacionController {

    private static final ZoneId ZONA_CAJA = ZoneId.of("America/El_Salvador");

    private final PermisosEmpleado permisos;
    private final RecaudacionRepository recaudacion;
    private final CarteraFinancieraRepository cartera;
    private final ObjectMapper json;

    public record Resumen(String sede, List<RecaudacionRepository.TotalPorMetodo> filas) {}

    @GetMapping
    public Resumen resumen(Authentication autenticacion,
                           @RequestParam("desde") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                           @RequestParam("hasta") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        var alcance = permisos.alcanceRecaudacion(autenticacion);
        validarRango(desde, hasta);
        return new Resumen(alcance.nombreSede(),
                recaudacion.resumir(alcance.idSede(), inicioDelDia(desde), inicioDelDia(hasta.plusDays(1))));
    }

    @GetMapping("/{idOperador}/movimientos")
    public List<RecaudacionRepository.Movimiento> movimientos(
            Authentication autenticacion,
            @PathVariable("idOperador") Long idOperador,
            @RequestParam("desde") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam("hasta") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        var alcance = permisos.alcanceRecaudacion(autenticacion);
        validarRango(desde, hasta);
        return recaudacion.listarMovimientos(alcance.idSede(), idOperador,
                inicioDelDia(desde), inicioDelDia(hasta.plusDays(1)), "", "", PageRequest.of(0, 50)).getContent();
    }

    public record Detalle(List<RecaudacionRepository.Movimiento> filas, int pagina, boolean haySiguiente) {}

    @GetMapping("/{idOperador}/detalle")
    public Detalle detalle(Authentication autenticacion, @PathVariable("idOperador") Long idOperador,
                          @RequestParam("desde") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                          @RequestParam("hasta") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                          @RequestParam(name = "metodo", defaultValue = "") String metodo,
                          @RequestParam(name = "buscar", defaultValue = "") String buscar,
                          @RequestParam(name = "pagina", defaultValue = "0") int pagina) {
        var alcance = permisos.alcanceRecaudacion(autenticacion);
        validarRango(desde, hasta);
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 20 || buscar.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisa los filtros del detalle.");
        }
        var resultado = recaudacion.listarMovimientos(alcance.idSede(), idOperador,
                inicioDelDia(desde), inicioDelDia(hasta.plusDays(1)), metodo, buscar.strip(), PageRequest.of(pagina, 20));
        return new Detalle(resultado.getContent(), pagina, resultado.hasNext());
    }

    @GetMapping("/cartera")
    public JsonNode cartera(Authentication autenticacion,
            @RequestParam(name = "ciclo", required = false) Long ciclo) throws java.io.IOException {
        var alcance = permisos.alcanceRecaudacion(autenticacion);
        return json.readTree(cartera.resumen(alcance.idSede(), ciclo, LocalDate.now(ZONA_CAJA)));
    }

    private OffsetDateTime inicioDelDia(LocalDate fecha) {
        return fecha.atStartOfDay(ZONA_CAJA).toOffsetDateTime();
    }

    private void validarRango(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde) || desde.getYear() < 1 || hasta.getYear() > 9999) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisa el rango de fechas.");
        }
    }
}