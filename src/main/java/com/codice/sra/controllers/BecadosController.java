package com.codice.sra.controllers;

import com.codice.sra.dtos.*;
import com.codice.sra.services.BecadosService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/finanzas/becados")
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'FINANZAS') or @permisosEmpleado.puede(authentication, 'finanzas/becados')")
public class BecadosController {
    private final BecadosService service;
    public BecadosController(BecadosService service) { this.service = service; }

    @GetMapping
    public GestionBecadosResponseDTO listar(@RequestParam(required = false) Long idSede,
            @RequestParam(required = false) Long idBeneficio,
            @RequestParam(required = false) Long idEstadoBeneficio,
            @RequestParam(required = false) String cumplimiento,
            @RequestParam(required = false) String busqueda) {
        return service.listar(idSede, idBeneficio, idEstadoBeneficio, cumplimiento, busqueda);
    }

    @GetMapping("/{idEstudianteBeneficio}/detalle")
    public BecadoDetalleDTO detalle(@PathVariable Long idEstudianteBeneficio) {
        return service.detalle(idEstudianteBeneficio);
    }

    @PatchMapping("/{idEstudianteBeneficio}/estado")
    public ResponseEntity<Void> cambiarEstado(@PathVariable Long idEstudianteBeneficio,
                                               @RequestBody CambiarEstadoBecadoRequestDTO request) {
        service.cambiarEstado(idEstudianteBeneficio, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/asignar")
    public ResponseEntity<BecadoResumenDTO> asignar(@RequestBody AsignarBeneficioBecadoRequestDTO request) {
        return ResponseEntity.ok(service.asignar(request));
    }

    @GetMapping("/{idEstudianteBeneficio}/constancia-pdf")
    public ResponseEntity<byte[]> constancia(@PathVariable Long idEstudianteBeneficio) {
        BecadosService.ConstanciaPdf pdf = service.constanciaPdf(idEstudianteBeneficio);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.inline().filename(pdf.filename()).build());
        return ResponseEntity.ok().headers(headers).body(pdf.bytes());
    }
}
