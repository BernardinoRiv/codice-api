package com.codice.sra.services;

import com.codice.sra.dtos.*;
import com.codice.sra.exceptions.GrupoException;
import com.codice.sra.models.*;
import com.codice.sra.repositories.*;
import com.codice.sra.utils.CicloCodigoUtil;
import com.codice.sra.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CicloService {

    private final CicloRepository cicloRepository;
    private final EstadoCicloRepository estadoCicloRepository;
    private final GrupoRepository grupoRepository;
    private final HorarioRepository horarioRepository;
    private final FinanzasService finanzasService;
    private final ConceptoCobroRepository conceptoCobroRepository;
    private final CicloMatriculaValidatorService cicloMatriculaValidatorService;

    private static final ZoneId ZONA_ACTIVACION = ZoneId.of("America/El_Salvador");
    private final ProgramacionActivacionCicloRepository programacionActivacionCicloRepository;
    private final UsuarioRepository usuarioRepository;
    private final SecurityUtils securityUtils;
    private final EmailService emailService;
    private final AuditoriaService auditoriaService;
    private final ArancelesCicloPdfService arancelesCicloPdfService;

    @Transactional(readOnly = true)
    public Ciclo obtenerCicloParaNuevoIngreso() {
        return cicloMatriculaValidatorService.resolverCicloHabilParaMatricula().ciclo();
    }

    /**
     * Resuelve el ciclo lectivo operativo asegurando que el frontend y el endpoint
     * /api/v1/ciclos/operativo-oferta consuman exactamente la misma regla de negocio.
     */
    @Transactional(readOnly = true)
    public CicloOperativoDTO obtenerCicloParaOferta() {
        Ciclo ciclo = obtenerCicloParaNuevoIngreso();

        String estado = (ciclo.getEstadoCiclo() != null && ciclo.getEstadoCiclo().getEstadoCiclo() != null)
                ? ciclo.getEstadoCiclo().getEstadoCiclo().trim().toUpperCase()
                : "PLANIFICADO";

        // El estado PLANIFICACION es un borrador interno; solo PLANIFICADO habilita pre-matrícula.
        boolean esPlanificacion = "PLANIFICADO".equals(estado);

        return new CicloOperativoDTO(
                ciclo.getIdCiclo(),
                ciclo.getCodigoCiclo(),
                ciclo.getAnio(),
                ciclo.getNumeroCiclo(),
                estado,
                ciclo.getFechaInicio(),
                ciclo.getFechaFin(),
                esPlanificacion
        );
    }

    @Transactional(readOnly = true)
    public SiguienteCicloSugeridoDTO sugerirSiguienteCiclo() {
        return cicloRepository.findUltimoCicloRegistrado()
                .map(ultimo -> {
                    int siguienteAnio = ultimo.getAnio();
                    int siguienteNumero = (ultimo.getNumeroCiclo() == 1) ? 2 : 1;

                    if (siguienteNumero == 1) {
                        siguienteAnio++;
                    }

                    String codigoSugerido = CicloCodigoUtil.generarCodigoCiclo(siguienteNumero, siguienteAnio);
                    String descripcion = String.format("Ciclo %02d - Año %d (Semestre %d)",
                            siguienteNumero, siguienteAnio, siguienteNumero);

                    return new SiguienteCicloSugeridoDTO(siguienteAnio, siguienteNumero, codigoSugerido, descripcion);
                })
                .orElseGet(() -> {
                    int anioActual = LocalDate.now().getYear();
                    String codigoInicial = CicloCodigoUtil.generarCodigoCiclo(1, anioActual);
                    return new SiguienteCicloSugeridoDTO(anioActual, 1, codigoInicial, "Ciclo 01 - Año " + anioActual);
                });
    }

    /**
     * Registra un ciclo en PLANIFICACIÓN con validación de ventanas temporales.
     */
    @Transactional(rollbackFor = Exception.class)
    public CicloOperativoDTO registrarCicloPlanificado(CrearCicloPlanificacionDTO dto) {
        // Regla: No permitir más de un ciclo en planificación de manera simultánea
        if (cicloRepository.findCicloEnPlanificacion().isPresent()) {
            throw GrupoException.reglaNegocio(
                    "Ya existe un ciclo lectivo en PLANIFICACIÓN. Debe activarlo antes de proyectar el siguiente.");
        }

        SiguienteCicloSugeridoDTO sugerido = sugerirSiguienteCiclo();

        if (cicloRepository.existsByAnioAndNumeroCiclo(sugerido.anio(), sugerido.numeroCiclo())) {
            throw GrupoException.conflicto(
                    String.format("El ciclo %s ya se encuentra registrado en el sistema.", sugerido.codigoSugerido()));
        }

        EstadoCiclo estadoPlanificacion = estadoCicloRepository.findByEstadoCicloIgnoreCase("PLANIFICACION")
                .orElseThrow(() -> GrupoException.noEncontrado("Estado 'PLANIFICACION' no configurado en el catálogo."));

        // Definición de fechas institucionales predeterminadas según el semestre
        LocalDate fechaInicioAdministrativa;
        LocalDate fechaFinAdministrativa;

        if (sugerido.numeroCiclo() == 1) {
            fechaInicioAdministrativa = LocalDate.of(sugerido.anio(), 1, 1);
            fechaFinAdministrativa = LocalDate.of(sugerido.anio(), 6, 30);
        } else {
            fechaInicioAdministrativa = LocalDate.of(sugerido.anio(), 7, 1);
            fechaFinAdministrativa = LocalDate.of(sugerido.anio(), 12, 31);
        }

        Ciclo nuevoCiclo = Ciclo.builder()
                .estadoCiclo(estadoPlanificacion)
                .anio(sugerido.anio())
                .numeroCiclo(sugerido.numeroCiclo())
                .codigoCiclo(sugerido.codigoSugerido())
                .fechaInicio(fechaInicioAdministrativa)
                .fechaFin(fechaFinAdministrativa)
                .build();

        Ciclo persistido = cicloRepository.save(nuevoCiclo);
        log.info("Ciclo [{}] registrado con vigencia fija [{} al {}]",
                persistido.getCodigoCiclo(), fechaInicioAdministrativa, fechaFinAdministrativa);

        // Clonación de aranceles del ciclo anterior
        Optional<Ciclo> cicloAnteriorOpt = cicloRepository.findCicloActivo();

        if (cicloAnteriorOpt.isPresent()) {
            Long idCicloAnterior = cicloAnteriorOpt.get().getIdCiclo();
            Long idCicloNuevo = persistido.getIdCiclo();

            try {
                int clonados = finanzasService.clonarArancelesCicloAnterior(idCicloAnterior, idCicloNuevo);
                log.info("Finanzas: {} aranceles clonados del ciclo previo ID [{}] al nuevo ciclo ID [{}]",
                        clonados, idCicloAnterior, idCicloNuevo);
            } catch (Exception ex) {
                log.error("Fallo al clonar aranceles para el ciclo ID [{}]: {}", persistido.getIdCiclo(), ex.getMessage());
                // Lanzamos GrupoException para forzar el ROLLBACK de cicloRepository.save(nuevoCiclo)
                throw GrupoException.reglaNegocio(
                        "No se pudo completar la creación del ciclo. Fallo en módulo de aranceles: " + ex.getMessage());
            }
        } else {
            log.warn("No se encontró ciclo anterior activo. Se omite clonación de aranceles.");
        }

        return new CicloOperativoDTO(
                persistido.getIdCiclo(),
                persistido.getCodigoCiclo(),
                persistido.getAnio(),
                persistido.getNumeroCiclo(),
                estadoPlanificacion.getEstadoCiclo(),
                persistido.getFechaInicio(),
                persistido.getFechaFin(),
                true
        );
    }

    /**
     * Consulta los periodos en planificación con el número de secciones asociadas.
     */
    @Transactional(readOnly = true)
    public List<CicloPlanificacionDTO> listarCiclosEnPlanificacion() {
        return convertirCiclosParaTabla(cicloRepository.findAllEnPlanificacion());
    }

    @Transactional(readOnly = true)
    public List<CicloPlanificacionDTO> listarCiclosParaGestion() {
        return convertirCiclosParaTabla(obtenerTodosLosCiclos());
    }

    private List<CicloPlanificacionDTO> convertirCiclosParaTabla(List<Ciclo> ciclos) {
        return ciclos.stream()
                .map(c -> new CicloPlanificacionDTO(
                        c.getIdCiclo(),
                        c.getCodigoCiclo(),
                        c.getAnio(),
                        c.getNumeroCiclo(),
                        c.getFechaInicio(),
                        c.getFechaFin(),
                        c.getEstadoCiclo() != null ? c.getEstadoCiclo().getEstadoCiclo() : "DESCONOCIDO",
                        (long) (c.getGrupos() != null ? c.getGrupos().size() : 0)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public ArancelesAperturaDTO obtenerArancelesApertura(Long idCiclo) {
        Ciclo ciclo = cicloRepository.findById(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        List<ConceptoCobro> conceptos = conceptoCobroRepository.findByCiclo_IdCicloAndActivoTrue(idCiclo);

        ConceptoCobro matPre = null;
        ConceptoCobro cuoPre = null;
        ConceptoCobro matMae = null;
        ConceptoCobro cuoMae = null;

        for (ConceptoCobro c : conceptos) {
            if (c.getTipoCobro() != null && c.getTipoCobro().getIdTipoCobro() != null) {
                long tipoId = c.getTipoCobro().getIdTipoCobro();

                // Pregrado
                if (tipoId == 1L) {
                    matPre = c; // Matrícula de Pregrado ($70.00)
                } else if (tipoId == 2L) {
                    cuoPre = c; // Cuota Mensual de Pregrado ($70.00)
                }

                // Maestría (Prioridad Docencia Universitaria 6 y 7, con fallback a 8 y 9)
                else if (tipoId == 6L || (tipoId == 8L && matMae == null)) {
                    matMae = c; // Matrícula de Maestría ($100.00 / $120.00)
                } else if (tipoId == 7L || (tipoId == 9L && cuoMae == null)) {
                    cuoMae = c; // Cuota Mensual de Maestría ($100.00 / $130.00)
                }
            }
        }

        boolean completos = (matPre != null && cuoPre != null);

        return new ArancelesAperturaDTO(
                ciclo.getIdCiclo(),
                matPre != null ? matPre.getIdConceptoCobro() : null,
                matPre != null ? matPre.getMontoBase() : BigDecimal.ZERO,
                cuoPre != null ? cuoPre.getIdConceptoCobro() : null,
                cuoPre != null ? cuoPre.getMontoBase() : BigDecimal.ZERO,
                matMae != null ? matMae.getIdConceptoCobro() : null,
                matMae != null ? matMae.getMontoBase() : BigDecimal.ZERO,
                cuoMae != null ? cuoMae.getIdConceptoCobro() : null,
                cuoMae != null ? cuoMae.getMontoBase() : BigDecimal.ZERO,
                completos
        );
    }


    @Transactional(rollbackFor = Exception.class)
    public void eliminarCicloPlanificado(Long idCiclo) {
        log.info("Iniciando purga controlada del ciclo ID [{}]...", idCiclo);

        // 1. Obtención y validación de existencia
        Ciclo ciclo = cicloRepository.findById(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("El ciclo lectivo especificado no existe."));

        // 2. Programación Defensiva (Fail-Fast): Validar estado de borrador
        String estadoActual = (ciclo.getEstadoCiclo() != null && ciclo.getEstadoCiclo().getEstadoCiclo() != null)
                ? ciclo.getEstadoCiclo().getEstadoCiclo().trim().toUpperCase()
                : "";

        if (!"PLANIFICACION".equals(estadoActual) && !"EN_PLANIFICACION".equals(estadoActual)) {
            throw GrupoException.reglaNegocio(String.format(
                    "Operación denegada: No se puede eliminar el ciclo '%s' porque su estado es '%s'. " +
                            "Solo los ciclos en fase de planificación pueden purgarse.",
                    ciclo.getCodigoCiclo(), estadoActual));
        }

        // 3.Purgar los aranceles/conceptos clonados del ciclo
        conceptoCobroRepository.deleteByCiclo_IdCiclo(idCiclo);
        log.info("Aranceles clonados del ciclo [{}] purgados satisfactoriamente.", ciclo.getCodigoCiclo());

        // 4. Obtener SOLO IDs de los grupos para limpiar horarios (sin cargar entidades Grupo a memoria)
        List<Long> idsGrupos = grupoRepository.findIdsByCiclo_IdCiclo(idCiclo);

        if (!idsGrupos.isEmpty()) {
            // Borrar horarios de esos grupos
            horarioRepository.deleteByGrupo_IdGrupoIn(idsGrupos);

            // Borrar los grupos directamente a nivel SQL
            grupoRepository.deleteByCiclo_IdCiclo(idCiclo);
            log.info("Se purgaron los horarios y grupos asociados al ciclo [{}]", ciclo.getCodigoCiclo());
        }

        // 5. Purga final del ciclo lectivo
        cicloRepository.delete(ciclo);
        log.info("Ciclo lectivo [{}] purgado satisfactoriamente del sistema.", ciclo.getCodigoCiclo());
    }

    @Transactional(rollbackFor = Exception.class)
    public CicloOperativoDTO confirmarPlanificacion(Long idCiclo) {
        log.info("Iniciando confirmación de planificación para ciclo ID [{}]...", idCiclo);

        // 1. Validar existencia de ciclo
        Ciclo ciclo = cicloRepository.findById(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        String estadoActual = ciclo.getEstadoCiclo() != null
                ? ciclo.getEstadoCiclo().getEstadoCiclo().trim().toUpperCase()
                : "";

        // 2. Fail-Fast: Solo se puede confirmar lo que está en preparación
        if (!"EN_PLANIFICACION".equals(estadoActual) && !"PLANIFICACION".equals(estadoActual)) {
            throw GrupoException.conflicto(String.format(
                    "El ciclo %s no puede ser confirmado porque su estado actual es '%s' (se requiere EN_PLANIFICACION).",
                    ciclo.getCodigoCiclo(), estadoActual));
        }

        // 3. Regla de Integridad Financiera: Debe tener aranceles configurados
        boolean tieneAranceles = conceptoCobroRepository.existsByCiclo_IdCiclo(idCiclo);
        if (!tieneAranceles) {
            throw GrupoException.reglaNegocio(String.format(
                    "No se puede confirmar la planificación del ciclo %s: No posee ningún arancel configurado.",
                    ciclo.getCodigoCiclo()));
        }

        boolean tieneSecciones = grupoRepository.existsByCiclo_IdCiclo(idCiclo);
        if (!tieneSecciones) {
            throw GrupoException.reglaNegocio(String.format(
                    "Operación denegada: El ciclo %s no posee ninguna materia o sección registrada. " +
                            "Debe registrar la oferta académica antes de confirmar la planificación.",
                    ciclo.getCodigoCiclo()));
        }

        // 4. Obtener estado PLANIFICADO del catálogo
        EstadoCiclo estadoPlanificado = estadoCicloRepository.findByEstadoCicloIgnoreCase("PLANIFICADO")
                .orElseThrow(() -> GrupoException.noEncontrado("Estado 'PLANIFICADO' no configurado en el catálogo."));

        // 5. Transición de estado inmutable
        ciclo.setEstadoCiclo(estadoPlanificado);
        Ciclo cicloGuardado = cicloRepository.save(ciclo);
        log.info("Ciclo [{}] pasó exitosamente a estado PLANIFICADO con su oferta académica fijada.", cicloGuardado.getCodigoCiclo());

        // 6. Retornar DTO operativo intacto (esPlanificacion = true)
        return new CicloOperativoDTO(
                cicloGuardado.getIdCiclo(),
                cicloGuardado.getCodigoCiclo(),
                cicloGuardado.getAnio(),
                cicloGuardado.getNumeroCiclo(),
                estadoPlanificado.getEstadoCiclo(),
                cicloGuardado.getFechaInicio(),
                cicloGuardado.getFechaFin(),
                true
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public ActivacionCicloResponseDTO ejecutarRelevoYActivacion(
            GenerarCobrosMasivosRequestDTO request) {
        return ejecutarRelevo(request, false);
    }

    private ActivacionCicloResponseDTO ejecutarRelevo(
            GenerarCobrosMasivosRequestDTO request, boolean automatico) {
        log.info("Iniciando relevo y activación formal para el ciclo ID [{}]", request.getIdCiclo());

        // 1. Fail-Fast: Validar aranceles obligatorios de Pregrado
        if (request.getIdMatriculaCarrera() == null || request.getIdCuotaCarrera() == null) {
            throw GrupoException.reglaNegocio(
                    "Debe especificar los aranceles obligatorios de matrícula y cuota para Pregrado.");
        }

        // 2. Obtener y validar el ciclo entrante
        Ciclo cicloNuevo = cicloRepository.findByIdParaProgramarActivacion(request.getIdCiclo())
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + request.getIdCiclo()));
        String estadoActual = cicloNuevo.getEstadoCiclo() != null
                ? cicloNuevo.getEstadoCiclo().getEstadoCiclo().toUpperCase()
                : "";

        // Regla estricta: Solo un ciclo formalmente PLANIFICADO puede ser promovido a ACTIVO
        if (!"PLANIFICADO".equals(estadoActual)) {
            throw GrupoException.conflicto(String.format(
                    "El ciclo %s no puede activarse directamente. Su estado actual es '%s' y debe estar 'PLANIFICADO'.",
                    cicloNuevo.getCodigoCiclo(), estadoActual));
        }

        if (!grupoRepository.existsByCiclo_IdCiclo(request.getIdCiclo())) {
            throw GrupoException.reglaNegocio(String.format(
                    "Operación denegada: El ciclo '%s' no posee ninguna materia o sección registrada. " +
                            "No se puede activar un ciclo lectivo sin oferta académica.",
                    cicloNuevo.getCodigoCiclo()));
        }

        LocalDate hoy = LocalDate.now(ZONA_ACTIVACION);
        DateTimeFormatter formatoFecha = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        // 2.1. Validar que el ciclo entrante ya haya alcanzado su fecha de inicio
        if (cicloNuevo.getFechaInicio() != null && hoy.isBefore(cicloNuevo.getFechaInicio())) {
            throw GrupoException.conflicto(String.format(
                    "Operación denegada: El ciclo entrante '%s' no puede activarse antes de su fecha de inicio (%s). Fecha actual: %s.",
                    cicloNuevo.getCodigoCiclo(),
                    cicloNuevo.getFechaInicio().format(formatoFecha),
                    hoy.format(formatoFecha)));
        }

        // 2.2. Validar que el ciclo actualmente activo ya haya finalizado según calendario
        Optional<Ciclo> cicloPrevioActivoOpt = cicloRepository.findCiclosActivos().stream().findFirst();
        if (cicloPrevioActivoOpt.isPresent()) {
            Ciclo cicloViejo = cicloPrevioActivoOpt.get();
            if (!cicloViejo.getIdCiclo().equals(cicloNuevo.getIdCiclo())
                    && cicloViejo.getFechaFin() != null
                    && hoy.isBefore(cicloViejo.getFechaFin())) {
                throw GrupoException.conflicto(String.format(
                        "Operación denegada: El ciclo activo actual '%s' aún no ha finalizado (su cierre está programado para el %s). Fecha actual: %s.",
                        cicloViejo.getCodigoCiclo(),
                        cicloViejo.getFechaFin().format(formatoFecha),
                        hoy.format(formatoFecha)));
            }
        }

        // 3. Obtener referencias inmutables de estados
        EstadoCiclo estadoActivo = estadoCicloRepository.findByEstadoCicloIgnoreCase("ACTIVO")
                .orElseThrow(() -> GrupoException.noEncontrado("Estado 'ACTIVO' no configurado en el catálogo."));

        EstadoCiclo estadoFinalizado = estadoCicloRepository.findByEstadoCicloIgnoreCase("FINALIZADO")
                .orElseThrow(() -> GrupoException.noEncontrado("Estado 'FINALIZADO' no configurado en el catálogo."));

        // 4. Disparar lógica contable del compañero (solo llega aquí si las fechas son válidas)
        int totalCobrosGenerados;
        try {
            totalCobrosGenerados = finanzasService.generarCobrosMatriculaAperturaCiclo(request);
            log.info("Finanzas generó satisfactoriamente {} cargos para el ciclo [{}]",
                    totalCobrosGenerados, cicloNuevo.getCodigoCiclo());
        } catch (Exception ex) {
            log.error("Fallo al generar cobros en módulo de finanzas: {}", ex.getMessage());
            // Provoca Rollback atómico de toda la operación
            throw GrupoException.reglaNegocio("Error en generación de cobros masivos: " + ex.getMessage());
        }

        // 5. Finalizar ciclo anterior activo (reutiliza el Optional ya consultado arriba)
        cicloPrevioActivoOpt.ifPresent(cicloViejo -> {
            if (!cicloViejo.getIdCiclo().equals(cicloNuevo.getIdCiclo())) {
                cicloViejo.setEstadoCiclo(estadoFinalizado);
                cicloRepository.save(cicloViejo);
                log.info("Ciclo saliente [{}] transicionado a FINALIZADO.", cicloViejo.getCodigoCiclo());
            }
        });

        // 6. Promover el ciclo nuevo a ACTIVO
        cicloNuevo.setEstadoCiclo(estadoActivo);
        cicloRepository.save(cicloNuevo);
        Optional<ProgramacionActivacionCiclo> programacionPendiente =
                programacionActivacionCicloRepository.findByCiclo_IdCiclo(cicloNuevo.getIdCiclo())
                        .filter(programacion ->
                                programacion.getEstado() == ProgramacionActivacionCiclo.Estado.PENDIENTE);

        Optional<String> correoProgramador = programacionPendiente
                .map(programacion -> programacion.getUsuarioProgramador().getCorreoInstitucional())
                .filter(correo -> !correo.isBlank());

        String destinatario = automatico
                ? correoProgramador.orElse(null)
                : correoProgramador.orElseGet(() ->
                usuarioRepository.findById(securityUtils.obtenerIdUsuarioAutenticado())
                        .map(Usuario::getCorreoInstitucional)
                        .orElse(null));

        programacionPendiente.ifPresent(programacion -> {
            programacion.setEstado(automatico
                    ? ProgramacionActivacionCiclo.Estado.EJECUTADA
                    : ProgramacionActivacionCiclo.Estado.CANCELADA);
            programacion.setFechaResolucion(OffsetDateTime.now(ZONA_ACTIVACION));
        });

        String codigoCiclo = cicloNuevo.getCodigoCiclo();
        log.info("Ciclo entrante [{}] transicionado a ACTIVO exitosamente.", codigoCiclo);

        ActivacionCicloResponseDTO respuesta = new ActivacionCicloResponseDTO(
                true,
                String.format("Ciclo %s activado exitosamente. Se generaron %d cobros institucionales.",
                        codigoCiclo, totalCobrosGenerados),
                cicloNuevo.getIdCiclo(),
                totalCobrosGenerados
        );

        enviarResultadoDespuesDeConfirmar(
                cicloNuevo.getIdCiclo(), destinatario, codigoCiclo, true, respuesta.mensaje());

        return respuesta;
    }


    private void enviarResultadoDespuesDeConfirmar(
            Long idCiclo, String destinatario, String codigoCiclo, boolean activado, String detalle) {
        if (destinatario == null || destinatario.isBlank()) {
            log.warn("No hay correo institucional para notificar el resultado del ciclo {}.", codigoCiclo);
            return;
        }

        OffsetDateTime fechaActivacion = OffsetDateTime.now(ZONA_ACTIVACION);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                byte[] informeAranceles = null;
                if (activado) {
                    try {
                        informeAranceles = arancelesCicloPdfService.generarInforme(idCiclo);
                    } catch (RuntimeException ex) {
                        log.warn("No se pudo generar el informe de aranceles del ciclo {}.", codigoCiclo, ex);
                    }
                }

                try {
                    emailService.enviarResultadoActivacionCiclo(
                            destinatario, codigoCiclo, fechaActivacion, activado, detalle, informeAranceles);
                } catch (RuntimeException ex) {
                    log.warn("No se pudo enviar el resultado de activación del ciclo {}.", codigoCiclo, ex);
                }
            }
        });
    }

    @Transactional(readOnly = true)
    public List<Ciclo> obtenerTodosLosCiclos() {
        // Ordenamos descendente para que el ciclo actual (ej. 02-2026) salga de primero
        return cicloRepository.findAll(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "idCiclo"));
    }

    //METODOS PARA LA ACTIVACION PROGRAMADA
    @Transactional(readOnly = true)
    public ProgramacionActivacionCicloResponseDTO consultarProgramacionActivacion(Long idCiclo) {
        Ciclo ciclo = cicloRepository.findById(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        return construirRespuestaProgramacion(
                primeraFechaValidaActivacion(ciclo),
                ZonedDateTime.now(ZONA_ACTIVACION),
                programacionActivacionCicloRepository.findByCiclo_IdCiclo(idCiclo).orElse(null));
    }

    @Transactional
    public ProgramacionActivacionCicloResponseDTO programarActivacion(
            Long idCiclo, ProgramarActivacionCicloRequestDTO request) {
        Ciclo ciclo = cicloRepository.findByIdParaProgramarActivacion(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        if (!"PLANIFICADO".equalsIgnoreCase(ciclo.getEstadoCiclo().getEstadoCiclo().trim())) {
            throw GrupoException.reglaNegocio("Solo se puede programar un ciclo en estado PLANIFICADO.");
        }
        if (!grupoRepository.existsByCiclo_IdCiclo(idCiclo)) {
            throw GrupoException.reglaNegocio("El ciclo debe tener al menos una sección registrada.");
        }
        if (!obtenerArancelesApertura(idCiclo).arancelesPregradoCompletos()) {
            throw GrupoException.reglaNegocio("El ciclo debe tener los aranceles de matrícula y cuota de pregrado.");
        }

        ZonedDateTime ahora = ZonedDateTime.now(ZONA_ACTIVACION);
        ZonedDateTime activacion = request.fechaActivacion().atZone(ZONA_ACTIVACION);
        LocalDate primeraFecha = primeraFechaValidaActivacion(ciclo);

        if (!activacion.toLocalDate().equals(primeraFecha)) {
            throw GrupoException.reglaNegocio(
                    "La activación automática solo se puede programar para el "
                            + primeraFecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ".");
        }

        if (!activacion.isAfter(ahora)) {
            throw GrupoException.reglaNegocio(
                    "Elige una hora futura del primer día válido. "
                            + "Si ese día ya pasó, usa la activación manual.");
        }

        ProgramacionActivacionCiclo programacion = programacionActivacionCicloRepository
                .findByCiclo_IdCiclo(idCiclo)
                .orElseGet(ProgramacionActivacionCiclo::new);

        programacion.setCiclo(ciclo);
        Usuario usuarioProgramador = usuarioRepository.getReferenceById(
                securityUtils.obtenerIdUsuarioAutenticado());
        String destinatario = usuarioProgramador.getCorreoInstitucional();

        if (destinatario == null || destinatario.isBlank()) {
            throw GrupoException.reglaNegocio(
                    "Tu usuario debe tener un correo institucional para programar la activación.");
        }

        programacion.setUsuarioProgramador(usuarioProgramador);
        programacion.setFechaActivacion(activacion.toOffsetDateTime());
        //programacion.setFechaRecordatorio(activacion.minusMinutes(3).toOffsetDateTime());
        programacion.setFechaRecordatorio(activacion.minusDays(5).toOffsetDateTime());
        programacion.setEstado(ProgramacionActivacionCiclo.Estado.PENDIENTE);
        programacion.setFechaRegistro(ahora.toOffsetDateTime());
        programacion.setFechaRecordatorioEnviado(null);
        programacion.setFechaResolucion(null);
        programacion.setUltimoError(null);

        programacionActivacionCicloRepository.save(programacion);
        return construirRespuestaProgramacion(primeraFecha, ahora, programacion);
    }

    @Transactional(readOnly = true)
    public Optional<AvisoActivacionCicloDTO> consultarAvisoActivacion() {
        ZonedDateTime ahora = ZonedDateTime.now(ZONA_ACTIVACION);

        return programacionActivacionCicloRepository
                .findFirstByEstadoAndCiclo_EstadoCiclo_EstadoCicloOrderByFechaActivacionAscIdProgramacionAsc(
                        ProgramacionActivacionCiclo.Estado.PENDIENTE, "PLANIFICADO")
                .map(programacion -> {
                    Ciclo ciclo = programacion.getCiclo();
                    ZonedDateTime activacion = programacion.getFechaActivacion()
                            .atZoneSameInstant(ZONA_ACTIVACION);

                    return new AvisoActivacionCicloDTO(
                            ciclo.getIdCiclo(),
                            ciclo.getCodigoCiclo(),
                            programacion.getFechaActivacion(),
                            Math.max(0, ChronoUnit.DAYS.between(
                                    ahora.toLocalDate(), activacion.toLocalDate())),
                            !activacion.isAfter(ahora),
                            !activacion.toLocalDate().equals(primeraFechaValidaActivacion(ciclo)));
                });
    }

    @Transactional(rollbackFor = Exception.class)
    public void ejecutarActivacionProgramada(Long idCiclo, OffsetDateTime fechaRegistro) {
        Ciclo ciclo = cicloRepository.findByIdParaProgramarActivacion(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        OffsetDateTime ahora = OffsetDateTime.now(ZONA_ACTIVACION);
        ProgramacionActivacionCiclo programacion =
                buscarProgramacionVencida(idCiclo, fechaRegistro, ahora).orElse(null);

        if (programacion == null) {
            return;
        }

        LocalDate diaProgramado = programacion.getFechaActivacion()
                .atZoneSameInstant(ZONA_ACTIVACION).toLocalDate();
        if (!diaProgramado.equals(primeraFechaValidaActivacion(ciclo))) {
            throw GrupoException.reglaNegocio(
                    "La fecha guardada ya no coincide con el primer día válido de activación.");
        }

        if (ahora.toLocalDate().isAfter(ciclo.getFechaFin())) {
            throw GrupoException.reglaNegocio("La vigencia del ciclo ya terminó.");
        }

        ArancelesAperturaDTO aranceles = obtenerArancelesApertura(idCiclo);
        GenerarCobrosMasivosRequestDTO request = new GenerarCobrosMasivosRequestDTO();
        request.setIdCiclo(idCiclo);
        request.setIdMatriculaCarrera(aranceles.idMatriculaPregrado());
        request.setIdCuotaCarrera(aranceles.idCuotaPregrado());
        request.setIdMatriculaMaestria(aranceles.idMatriculaMaestria());
        request.setIdCuotaMaestria(aranceles.idCuotaMaestria());

        ejecutarRelevo(request, true);
    }

    @Transactional
    public void registrarFalloActivacionProgramada(
            Long idCiclo, OffsetDateTime fechaRegistro, String motivo) {
        Ciclo ciclo = cicloRepository.findByIdParaProgramarActivacion(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        OffsetDateTime ahora = OffsetDateTime.now(ZONA_ACTIVACION);
        buscarProgramacionVencida(idCiclo, fechaRegistro, ahora).ifPresent(programacion -> {
            programacion.setEstado(ProgramacionActivacionCiclo.Estado.FALLIDA);
            programacion.setFechaResolucion(ahora);
            programacion.setUltimoError(motivo);

            enviarResultadoDespuesDeConfirmar(
                    idCiclo,
                    programacion.getUsuarioProgramador().getCorreoInstitucional(),
                    ciclo.getCodigoCiclo(),
                    false,
                    motivo);
        });
    }

    private Optional<ProgramacionActivacionCiclo> buscarProgramacionVencida(
            Long idCiclo, OffsetDateTime fechaRegistro, OffsetDateTime ahora) {
        return programacionActivacionCicloRepository.findByCiclo_IdCiclo(idCiclo)
                .filter(programacion ->
                        programacion.getEstado() == ProgramacionActivacionCiclo.Estado.PENDIENTE)
                .filter(programacion -> programacion.getFechaRegistro().isEqual(fechaRegistro))
                .filter(programacion -> !programacion.getFechaActivacion().isAfter(ahora));
    }

    @Transactional
    public void enviarRecordatorioActivacionPendiente(Long idCiclo) {
        Ciclo ciclo = cicloRepository.findByIdParaProgramarActivacion(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        ProgramacionActivacionCiclo programacion = programacionActivacionCicloRepository
                .findByCiclo_IdCiclo(idCiclo)
                .orElse(null);
        OffsetDateTime ahora = OffsetDateTime.now(ZONA_ACTIVACION);

        if (programacion == null
                || programacion.getEstado() != ProgramacionActivacionCiclo.Estado.PENDIENTE
                || !"PLANIFICADO".equals(ciclo.getEstadoCiclo().getEstadoCiclo())
                || programacion.getFechaRecordatorioEnviado() != null
                || programacion.getFechaRecordatorio().isAfter(ahora)
                || !programacion.getFechaActivacion().isAfter(ahora)) {
            return;
        }

        LocalDate fechaProgramada = programacion.getFechaActivacion()
                .atZoneSameInstant(ZONA_ACTIVACION).toLocalDate();
        if (!fechaProgramada.equals(primeraFechaValidaActivacion(ciclo))) {
            return;
        }

        emailService.enviarRecordatorioActivacionCiclo(
                programacion.getUsuarioProgramador().getCorreoInstitucional(),
                ciclo.getCodigoCiclo(),
                programacion.getFechaActivacion());
        programacion.setFechaRecordatorioEnviado(OffsetDateTime.now(ZONA_ACTIVACION));
    }

    @Transactional
    public void cancelarProgramacionActivacion(Long idCiclo) {
        cicloRepository.findByIdParaProgramarActivacion(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        ProgramacionActivacionCiclo programacion = programacionActivacionCicloRepository
                .findByCiclo_IdCiclo(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado(
                        "El ciclo no tiene una programación de activación."));

        if (programacion.getEstado() == ProgramacionActivacionCiclo.Estado.CANCELADA) {
            return;
        }

        if (programacion.getEstado() != ProgramacionActivacionCiclo.Estado.PENDIENTE) {
            throw GrupoException.reglaNegocio(
                    "Solo se puede cancelar una programación pendiente.");
        }

        programacion.setEstado(ProgramacionActivacionCiclo.Estado.CANCELADA);
        programacion.setFechaResolucion(ZonedDateTime.now(ZONA_ACTIVACION).toOffsetDateTime());

        auditoriaService.registrarEvento(
                "CANCELACION_PROGRAMACION_ACTIVACION",
                "programaciones_activacion_ciclo",
                programacion.getIdProgramacion(),
                String.format(
                        "Se canceló la activación programada del ciclo %s para el %s (hora de El Salvador).",
                        programacion.getCiclo().getCodigoCiclo(),
                        programacion.getFechaActivacion().atZoneSameInstant(ZONA_ACTIVACION)
                                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))));
    }

    private LocalDate primeraFechaValidaActivacion(Ciclo ciclo) {
        return cicloRepository.findCiclosActivos().stream()
                .filter(activo -> !activo.getIdCiclo().equals(ciclo.getIdCiclo()))
                .map(Ciclo::getFechaFin)
                .filter(fechaFin -> fechaFin.isAfter(ciclo.getFechaInicio()))
                .max(LocalDate::compareTo)
                .orElse(ciclo.getFechaInicio());
    }

    private ProgramacionActivacionCicloResponseDTO construirRespuestaProgramacion(
            LocalDate primeraFecha, ZonedDateTime ahora, ProgramacionActivacionCiclo programacion) {
        LocalDate hoy = ahora.toLocalDate();
        LocalDateTime primerMinutoFuturo = ahora.toLocalDateTime()
                .withSecond(0)
                .withNano(0)
                .plusMinutes(1);
        LocalDateTime inicioDiaPermitido = primeraFecha.atStartOfDay();

        LocalDateTime sugerencia = inicioDiaPermitido.isAfter(primerMinutoFuturo)
                ? inicioDiaPermitido
                : primerMinutoFuturo;

        if (!sugerencia.toLocalDate().equals(primeraFecha)) {
            sugerencia = null;
        }

        return new ProgramacionActivacionCicloResponseDTO(
                primeraFecha,
                sugerencia,
                !hoy.isBefore(primeraFecha),
                programacion == null ? null : programacion.getFechaActivacion(),
                programacion == null ? null : programacion.getEstado().name());
    }

}
