package com.codice.sra.controllers;

import com.codice.sra.services.EvaluacionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.List;

@RestController
@RequestMapping("/api/v1/evaluaciones")
@Tag(name = "Gestión de Evaluaciones")
public class EvaluacionController {

    @Autowired
    private EvaluacionService evaluacionService;

    @PostMapping("/{idEvaluacion}/publicar")
    @PreAuthorize("hasRole('DOCENTE')")
    @Operation(summary = "Publicar calificaciones de una evaluación")
    public ResponseEntity<?> publicarEvaluacion(@PathVariable Long idEvaluacion) {
        try {
            evaluacionService.publicarEvaluacion(idEvaluacion);
            return ResponseEntity.ok().build();
        } catch (RuntimeException e) {
            String mensaje = e.getMessage() == null ? "No se pudo publicar la evaluación." : e.getMessage();
            return ResponseEntity.badRequest().body(Map.of("exito", false, "mensaje", mensaje));
        }
    }

    @GetMapping({"/solicitudes", "/solicitudes/modificacion"})
    @PreAuthorize("hasAnyRole('ADMINISTRADOR','REGISTRO_ACADEMICO') or @permisosEmpleado.puede(authentication, 'calendario-evaluaciones')")
    public ResponseEntity<List<EvaluacionService.SolicitudGrupoDTO>> listarSolicitudes(
            @RequestParam(defaultValue = "TODAS") String estado) {
        return ResponseEntity.ok(evaluacionService.listarSolicitudes(estado));
    }

    @PostMapping("/solicitudes/resolver")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR','REGISTRO_ACADEMICO') or @permisosEmpleado.puede(authentication, 'calendario-evaluaciones')")
    public ResponseEntity<?> resolverSolicitudes(@RequestBody ResolverSolicitudesRequest request) {
        if (request == null || request.idsSolicitudes() == null || request.idsSolicitudes().isEmpty()
                || request.observacion() == null || request.observacion().trim().length() < 5) {
            return ResponseEntity.badRequest().body(Map.of("exito", false,
                    "mensaje", "idsSolicitudes debe contener elementos y observacion debe tener al menos 5 caracteres."));
        }
        evaluacionService.resolverSolicitudes(request.idsSolicitudes(), request.aprobada(), request.observacion());
        return ResponseEntity.ok(Map.of("exito", true, "mensaje", "Solicitudes resueltas."));
    }

    public record ResolverSolicitudesRequest(List<Long> idsSolicitudes, boolean aprobada, String observacion) {}
}
