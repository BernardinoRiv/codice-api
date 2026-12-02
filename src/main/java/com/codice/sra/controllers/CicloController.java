package com.codice.sra.controllers;

import com.codice.sra.dtos.*;
import com.codice.sra.models.Ciclo;
import com.codice.sra.services.CicloService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ciclos")
@RequiredArgsConstructor
public class CicloController {

    private final CicloService cicloService;

    /**
     * Endpoint consumido por la pantalla de Apertura de Sección.
     * Retorna el ciclo lectivo operativo (prioridad PLANIFICACIÓN, fallback ACTIVO)
     * para fijarlo en modo solo lectura (readonly).
     */
    @GetMapping("/operativo-oferta")
    public ResponseEntity<CicloOperativoDTO> obtenerCicloOperativo() {
        return ResponseEntity.ok(cicloService.obtenerCicloParaOferta());
    }

    /**
     * Retorna la proyección matemática del siguiente ciclo (ej. '01-2027')
     * para prellenar los campos bloqueados del modal de planificación.
     */
    @GetMapping("/siguiente-sugerido")
    @PreAuthorize("hasRole('ADMINISTRADOR') or hasRole('EMPLEADO')")
    public ResponseEntity<SiguienteCicloSugeridoDTO> obtenerSiguienteSugerido() {
        return ResponseEntity.ok(cicloService.sugerirSiguienteCiclo());
    }

    /**
     * Registra un nuevo ciclo lectivo en estado PLANIFICACIÓN.
     */
    @PostMapping("/planificacion")
    @PreAuthorize("hasRole('ADMINISTRADOR') or hasRole('EMPLEADO')")
    public ResponseEntity<CicloOperativoDTO> crearCicloPlanificado(
            @RequestBody(required = false) CrearCicloPlanificacionDTO dto) {
        CicloOperativoDTO creado = cicloService.registrarCicloPlanificado(
                dto != null ? dto : new CrearCicloPlanificacionDTO());

        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    /**
     * Lista todos los periodos en estado PLANIFICACIÓN junto con el número de secciones
     * ya configuradas, alimentando la tabla de relevo institucional.
     */
    @GetMapping("/en-planificacion")
    @PreAuthorize("hasRole('ADMINISTRADOR') or hasRole('EMPLEADO') or hasRole('FINANZAS')")
    public ResponseEntity<List<CicloPlanificacionDTO>> listarEnPlanificacion() {
        return ResponseEntity.ok(cicloService.listarCiclosEnPlanificacion());
    }

    @GetMapping("/gestion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'REGISTRO_ACADEMICO', 'EMPLEADO')")
    public ResponseEntity<List<CicloPlanificacionDTO>> listarCiclosParaGestion() {
        return ResponseEntity.ok(cicloService.listarCiclosParaGestion());
    }

    // Botón: "Confirmar Planificación"
    @PatchMapping("/{idCiclo}/confirmar-planificacion")
    @PreAuthorize("hasRole('ADMINISTRADOR') or hasRole('EMPLEADO')")
    @Operation(summary = "Confirmar planificación: Pasa el ciclo a PLANIFICADO (permite prematrícula)")
    public ResponseEntity<CicloOperativoDTO> confirmarPlanificacion(@PathVariable Long idCiclo) {
        CicloOperativoDTO dto = cicloService.confirmarPlanificacion(idCiclo);
        return ResponseEntity.ok(dto);
    }

    // Botón: "Activar / Relevo Institucional" (o ejecutado por el Scheduler)
    @PostMapping("/activar")
    @PreAuthorize("hasRole('ADMINISTRADOR') or hasRole('EMPLEADO')")
    @Operation(summary = "Relevo definitivo: Pasa de PLANIFICADO a ACTIVO y genera cobros masivos")
    public ResponseEntity<ActivacionCicloResponseDTO> activarCiclo(
            @Valid @RequestBody GenerarCobrosMasivosRequestDTO request) {
        ActivacionCicloResponseDTO response = cicloService.ejecutarRelevoYActivacion(request);
        return ResponseEntity.ok(response);
    }


    @DeleteMapping("/{idCiclo}")
    @PreAuthorize("hasRole('ADMINISTRADOR') or hasRole('EMPLEADO')")
    @Operation(summary = "Eliminar un ciclo en estado PLANIFICACIÓN",
            description = "Purga de forma atómica un ciclo lectivo en preparación junto a sus secciones y horarios asociados.")
    public ResponseEntity<Void> eliminarCicloPlanificado(@PathVariable Long idCiclo) {
        cicloService.eliminarCicloPlanificado(idCiclo);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{idCiclo}/aranceles-apertura")
    public ResponseEntity<ArancelesAperturaDTO> obtenerArancelesApertura(@PathVariable Long idCiclo) {
        return ResponseEntity.ok(cicloService.obtenerArancelesApertura(idCiclo));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'REGISTRO_ACADEMICO', 'FINANZAS', 'ESTUDIANTE') or @permisosEmpleado.puede(authentication, 'panel-administracion')")
    public ResponseEntity<List<Map<String, Object>>> listarTodosLosCiclos() {
        try {
            List<com.codice.sra.models.Ciclo> ciclos = cicloService.obtenerTodosLosCiclos();
            List<Map<String, Object>> respuesta = new java.util.ArrayList<>();

            for (com.codice.sra.models.Ciclo c : ciclos) {
                Map<String, Object> map = new java.util.HashMap<>();
                map.put("idCiclo", c.getIdCiclo());
                map.put("codigoCiclo", c.getCodigoCiclo());
                map.put("estadoCiclo", c.getEstadoCiclo() != null ? c.getEstadoCiclo().getEstadoCiclo() : "DESCONOCIDO");

                respuesta.add(map);
            }

            return ResponseEntity.ok(respuesta);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/{idCiclo}/programacion-activacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'EMPLEADO')")
    public ResponseEntity<ProgramacionActivacionCicloResponseDTO> consultarProgramacionActivacion(
            @PathVariable Long idCiclo) {
        return ResponseEntity.ok(cicloService.consultarProgramacionActivacion(idCiclo));
    }

    @PutMapping("/{idCiclo}/programacion-activacion")
    @PreAuthorize("hasRole('ADMINISTRADOR') or @permisosEmpleado.puede(authentication, 'ciclos-planificacion')")
    public ResponseEntity<ProgramacionActivacionCicloResponseDTO> programarActivacion(
            @PathVariable Long idCiclo,
            @Valid @RequestBody ProgramarActivacionCicloRequestDTO request) {
        return ResponseEntity.ok(cicloService.programarActivacion(idCiclo, request));
    }

    @GetMapping("/aviso-activacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'REGISTRO_ACADEMICO', 'EMPLEADO')")
    public ResponseEntity<AvisoActivacionCicloDTO> consultarAvisoActivacion() {
        return cicloService.consultarAvisoActivacion()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/{idCiclo}/programacion-activacion")
    @PreAuthorize("hasRole('ADMINISTRADOR') or @permisosEmpleado.puede(authentication, 'ciclos-planificacion')")
    public ResponseEntity<Void> cancelarProgramacionActivacion(@PathVariable Long idCiclo) {
        cicloService.cancelarProgramacionActivacion(idCiclo);
        return ResponseEntity.noContent().build();
    }



}
