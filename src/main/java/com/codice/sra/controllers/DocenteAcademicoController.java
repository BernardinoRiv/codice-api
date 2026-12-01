package com.codice.sra.controllers;

import com.codice.sra.dtos.*;
import com.codice.sra.services.DocenteAcademicoService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/docente")
public class DocenteAcademicoController {
    private final DocenteAcademicoService service;
    public DocenteAcademicoController(DocenteAcademicoService service) { this.service = service; }
    @GetMapping("/dashboard") public DocenteDashboardDTO dashboard() { return service.dashboard(); }
    @GetMapping("/estudiantes") public DirectorioEstudiantesDocenteDTO estudiantes(@RequestParam(required = false) Long idGrupo) { return service.directorio(idGrupo); }
    @GetMapping("/estudiantes/{idInscripcion}/detalle") public FichaEstudianteDocenteDTO detalle(@PathVariable Long idInscripcion) { return service.ficha(idInscripcion); }
    @GetMapping("/historial-ciclos") public HistorialCiclosDocenteDTO historial() { return service.historial(); }
}
