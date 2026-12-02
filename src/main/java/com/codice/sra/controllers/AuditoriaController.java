package com.codice.sra.controllers;

import com.codice.sra.dtos.AuditoriaItemDTO;
import com.codice.sra.dtos.AuditoriaResumenFiltrosDTO;
import com.codice.sra.services.ConsultaAuditoriaService;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auditoria")
@PreAuthorize("hasRole('ADMINISTRADOR') or @permisosEmpleado.puede(authentication, 'auditoria')")
public class AuditoriaController {
    private final ConsultaAuditoriaService service;

    public AuditoriaController(ConsultaAuditoriaService service) { this.service = service; }

    @GetMapping
    public PaginaAuditoriaDTO consultar(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "15") int size,
                                        @RequestParam(required = false) String q,
                                        @RequestParam(required = false) String tabla,
                                        @RequestParam(required = false) String accion,
                                        @RequestParam(required = false) Long idUsuario,
                                        @RequestParam(required = false) Boolean soloSistema,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta) {
        Page<AuditoriaItemDTO> result = service.buscar(page, size, q, tabla, accion, idUsuario,
                soloSistema, fechaDesde, fechaHasta);
        return new PaginaAuditoriaDTO(result.getContent(), result.getTotalElements(), result.getTotalPages(),
                result.getNumber(), result.getSize());
    }

    @GetMapping("/resumen-filtros")
    public AuditoriaResumenFiltrosDTO resumenFiltros() { return service.resumenFiltros(); }

    public record PaginaAuditoriaDTO(List<AuditoriaItemDTO> content, long totalElements, int totalPages,
                                     int number, int size) {}
}
