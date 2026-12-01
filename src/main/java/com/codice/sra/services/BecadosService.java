package com.codice.sra.services;

import com.codice.sra.dtos.*;
import com.codice.sra.models.*;
import com.codice.sra.repositories.*;
import jakarta.persistence.EntityManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class BecadosService {
    private final EstudianteBeneficioRepository estudianteBeneficios;
    private final BeneficioRepository beneficios;
    private final EstadoBeneficioEstudianteRepository estadosBeneficioEstudiante;
    private final CargoEstudianteRepository cargos;
    private final EstudianteRepository estudiantes;
    private final InscripcionRepository inscripciones;
    private final CalificacionRepository calificaciones;
    private final CicloRepository ciclos;
    private final EstudianteCarreraRepository trayectorias;
    private final BeneficioCobroRepository beneficiosCobro;
    private final ConceptoCobroRepository conceptosCobro;
    private final PeriodoEvaluacionRepository periodos;
    private final PeriodoTipoEvaluacionRepository tiposPeriodo;
    private final AuditoriaService auditoria;
    private final ComprobantePdfService pdfService;
    private final EntityManager entityManager;

    public BecadosService(EstudianteBeneficioRepository estudianteBeneficios, BeneficioRepository beneficios,
            EstadoBeneficioEstudianteRepository estadosBeneficioEstudiante, CargoEstudianteRepository cargos,
            EstudianteRepository estudiantes, InscripcionRepository inscripciones,
            CalificacionRepository calificaciones, CicloRepository ciclos,
            EstudianteCarreraRepository trayectorias, BeneficioCobroRepository beneficiosCobro,
            ConceptoCobroRepository conceptosCobro, PeriodoEvaluacionRepository periodos,
            PeriodoTipoEvaluacionRepository tiposPeriodo, AuditoriaService auditoria,
            ComprobantePdfService pdfService, EntityManager entityManager) {
        this.estudianteBeneficios=estudianteBeneficios; this.beneficios=beneficios;
        this.estadosBeneficioEstudiante=estadosBeneficioEstudiante; this.cargos=cargos;
        this.estudiantes=estudiantes; this.inscripciones=inscripciones; this.calificaciones=calificaciones;
        this.ciclos=ciclos; this.trayectorias=trayectorias; this.beneficiosCobro=beneficiosCobro;
        this.conceptosCobro=conceptosCobro; this.periodos=periodos; this.tiposPeriodo=tiposPeriodo;
        this.auditoria=auditoria; this.pdfService=pdfService; this.entityManager=entityManager;
    }

    @Transactional(readOnly = true)
    public GestionBecadosResponseDTO listar(Long idSede, Long idBeneficio, Long idEstado,
                                             String cumplimiento, String busqueda) {
        String filtroCum = cumplimiento == null || cumplimiento.isBlank() ? "TODOS" : cumplimiento.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("TODOS", "CUMPLE", "BAJO_MINIMO", "PRIMER_CICLO").contains(filtroCum))
            throw new IllegalArgumentException("cumplimiento debe ser TODOS, CUMPLE, BAJO_MINIMO o PRIMER_CICLO.");
        List<EstudianteBeneficio> todos = estudianteBeneficios.findAll();
        List<EstudianteBeneficio> activos = todos.stream().filter(this::esActivo).toList();
        long franja = activos.stream().filter(e -> esFranja(e.getBeneficio())).count();
        long otros = activos.stream().filter(e -> !esFranja(e.getBeneficio()) && beneficioVigente(e.getBeneficio())).count();
        long cumBajo = activos.stream().filter(e -> {
            BigDecimal cum = calcularCum(e.getEstudiante().getIdEstudiante());
            BigDecimal minimo = e.getBeneficio().getCumMinimo();
            return cum != null && minimo != null && cum.compareTo(minimo) < 0;
        }).count();

        List<BecadoResumenDTO> listado = todos.stream()
                .filter(e -> idBeneficio == null || e.getBeneficio().getIdBeneficio().equals(idBeneficio))
                .filter(e -> idEstado == null || e.getEstadoBeneficioEstudiante().getIdEstadoBeneficioEstudiante().equals(idEstado))
                .map(this::resumen)
                .filter(r -> idSede == null || Objects.equals(r.idSede(), idSede))
                .filter(r -> "TODOS".equals(filtroCum) || filtroCum.equals(r.estadoCumplimiento()))
                .filter(r -> coincideBusqueda(r, busqueda))
                .toList();
        BigDecimal subsidio = listado.stream().map(BecadoResumenDTO::subsidioCiclo)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        return new GestionBecadosResponseDTO(new GestionBecadosResponseDTO.Kpis(activos.size(), franja, otros,
                cumBajo, subsidio), listado);
    }

    @Transactional(readOnly = true)
    public BecadoDetalleDTO detalle(Long id) {
        EstudianteBeneficio eb = buscar(id);
        BecadoResumenDTO r = resumen(eb);
        List<Inscripcion> rows = inscripciones.findAllByEstudianteId(eb.getEstudiante().getIdEstudiante()).stream()
                .filter(i -> i.getGrupo().getCiclo().getEstadoCiclo().getIdEstadoCiclo() == 3L).toList();
        Map<Ciclo, List<Inscripcion>> porCiclo = rows.stream().collect(Collectors.groupingBy(i -> i.getGrupo().getCiclo()));
        List<BecadoDetalleDTO.CicloResumen> historial = porCiclo.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(Ciclo::getAnio).thenComparing(Ciclo::getNumeroCiclo)))
                .map(entry -> cicloResumen(entry.getKey(), entry.getValue())).toList();
        Ciclo ciclo = cicloActual();
        List<BecadoDetalleDTO.CargoCiclo> detalleCargos = ciclo == null ? List.of() : cargosEstudianteCiclo(eb.getEstudiante().getIdEstudiante(), ciclo)
                .stream().map(c -> new BecadoDetalleDTO.CargoCiclo(c.getConceptoCobro().getTipoCobro().getTipoCobro(),
                        c.getNumeroCuota(), c.getMontoBase(), c.getMontoDescuento(), c.getMontoTotal(),
                        c.getEstadoCargo().getEstadoCargo())).toList();
        return new BecadoDetalleDTO(r.idEstudianteBeneficio(), r.idEstudiante(), r.carnet(), r.nombreCompleto(),
                r.correoInstitucional(), r.idCarrera(), r.carrera(), r.idSede(), r.sede(), r.idBeneficio(),
                r.beneficio(), r.porcentaje(), r.monto(), r.cumMinimo(), r.cumActual(), r.estadoCumplimiento(),
                r.idEstadoBeneficio(), r.estadoBeneficio(), r.fechaAsignacion(), r.fechaVencimiento(),
                r.aprobadoPor(), r.subsidioCiclo(), r.cuotasPendientes(), r.saldoPendienteCiclo(), historial, detalleCargos);
    }

    @Transactional
    public void cambiarEstado(Long id, CambiarEstadoBecadoRequestDTO request) {
        if (request == null || request.idEstadoBeneficio() == null || request.motivo() == null || request.motivo().trim().isEmpty())
            throw new IllegalArgumentException("idEstadoBeneficio y motivo son obligatorios.");
        EstudianteBeneficio eb = buscar(id);
        EstadoBeneficioEstudiante estado = estadosBeneficioEstudiante.findById(request.idEstadoBeneficio())
                .orElseThrow(() -> new IllegalArgumentException("Estado de beneficio estudiantil no encontrado."));
        String anterior = eb.getEstadoBeneficioEstudiante().getEstadoBeneficioEstudiante();
        eb.setEstadoBeneficioEstudiante(estado);
        eb.setFechaAprobacion(LocalDateTime.now());
        estudianteBeneficios.save(eb);
        if (Boolean.TRUE.equals(request.recalcularCuotasPendientes())) {
            Ciclo ciclo = cicloActual();
            if (ciclo != null) {
                List<CargoEstudiante> pendientes = cargosEstudianteCiclo(eb.getEstudiante().getIdEstudiante(), ciclo).stream()
                        .filter(this::pendiente).toList();
                if (esActivo(eb)) {
                    pendientes.stream().filter(c -> c.getEstudianteBeneficio() == null
                                    || Objects.equals(c.getEstudianteBeneficio().getIdEstudianteBeneficio(), eb.getIdEstudianteBeneficio()))
                            .forEach(c -> aplicarDescuento(c, eb));
                } else {
                    pendientes.stream().filter(c -> c.getEstudianteBeneficio() != null
                                    && Objects.equals(c.getEstudianteBeneficio().getIdEstudianteBeneficio(), eb.getIdEstudianteBeneficio()))
                            .forEach(this::quitarDescuento);
                }
                cargos.saveAll(pendientes);
            }
        }
        auditoria.registrarEvento("CAMBIO_ESTADO_BENEFICIO_ESTUDIANTE", "estudiantes_beneficios", id,
                "Estado: " + anterior + " -> " + estado.getEstadoBeneficioEstudiante() + "; motivo: " + request.motivo().trim());
    }

    @Transactional
    public BecadoResumenDTO asignar(AsignarBeneficioBecadoRequestDTO request) {
        if (request == null || request.carnet() == null || request.carnet().isBlank()
                || request.idBeneficio() == null || request.observacion() == null || request.observacion().isBlank())
            throw new IllegalArgumentException("carnet, idBeneficio y observacion son obligatorios.");
        Estudiante estudiante = estudiantes.findByCarnet(request.carnet().trim())
                .orElseThrow(() -> new IllegalArgumentException("Estudiante no encontrado por carnet."));
        Beneficio beneficio = beneficios.findById(request.idBeneficio())
                .orElseThrow(() -> new IllegalArgumentException("Beneficio no encontrado."));
        if (!beneficioVigente(beneficio) || beneficio.getEstadoBeneficio() == null
                || !Boolean.TRUE.equals(beneficio.getEstadoBeneficio().getActivo()))
            throw new IllegalArgumentException("El beneficio no está vigente o activo.");
        EstadoBeneficioEstudiante estadoActivo = estadoActivo();
        boolean duplicado = estudianteBeneficios.findAll().stream().anyMatch(e ->
                Objects.equals(e.getEstudiante().getIdEstudiante(), estudiante.getIdEstudiante())
                        && Objects.equals(e.getBeneficio().getIdBeneficio(), beneficio.getIdBeneficio()) && esActivo(e));
        if (duplicado) throw new IllegalStateException("El estudiante ya tiene este beneficio activo.");

        Long usuarioId = usuarioAutenticadoId();
        EstudianteBeneficio eb = new EstudianteBeneficio();
        eb.setEstudiante(estudiante); eb.setBeneficio(beneficio); eb.setEstadoBeneficioEstudiante(estadoActivo);
        eb.setFechaSolicitud(LocalDateTime.now()); eb.setFechaAprobacion(LocalDateTime.now());
        eb.setUsuarioAprueba(entityManager.getReference(Usuario.class, usuarioId));
        eb = estudianteBeneficios.save(eb);
        final EstudianteBeneficio beneficioAsignado = eb;
        if (Boolean.TRUE.equals(request.aplicarACuotasPendientes())) {
            Ciclo ciclo = cicloActual();
            if (ciclo != null) {
                List<CargoEstudiante> pendientes = cargosEstudianteCiclo(estudiante.getIdEstudiante(), ciclo).stream()
                        .filter(this::pendiente).filter(this::esCuota).toList();
                pendientes.forEach(c -> aplicarDescuento(c, beneficioAsignado));
                cargos.saveAll(pendientes);
            }
        }
        auditoria.registrarEvento("ASIGNACION_BENEFICIO_ESTUDIANTE", "estudiantes_beneficios",
                eb.getIdEstudianteBeneficio(), "Carnet " + estudiante.getCarnet() + "; beneficio " + beneficio.getBeneficio()
                        + "; observación: " + request.observacion().trim());
        return resumen(eb);
    }

    @Transactional(readOnly = true)
    public ConstanciaPdf constanciaPdf(Long id) {
        EstudianteBeneficio eb = buscar(id);
        Estudiante estudiante = eb.getEstudiante();
        Ubicacion u = ubicacion(estudiante);
        Ciclo ciclo = cicloActual();
        if (ciclo == null) throw new IllegalStateException("No existe un ciclo operativo activo.");
        List<ConceptoCobro> conceptos = conceptosCobro.findByCiclo_IdCicloAndActivoTrue(ciclo.getIdCiclo());
        boolean pregrado = !esPosgrado(u.carrera().getNivel().getNivel());
        ConceptoCobro matricula = pregrado ? conceptoTipo(conceptos, 1L) : conceptoNivel(conceptos, u.carrera().getNombreCarrera(), true);
        ConceptoCobro cuota = pregrado ? conceptoTipo(conceptos, 2L) : conceptoNivel(conceptos, u.carrera().getNombreCarrera(), false);
        BigDecimal matriculaBase = matricula.getMontoBase(), cuotaBase = cuota.getMontoBase();
        BigDecimal descMatricula = descuentoAplicable(eb.getBeneficio(), matricula, matriculaBase);
        BigDecimal descCuota;
        if (esFranja(eb.getBeneficio())) {
            ConceptoCobro franja = conceptoTipo(conceptos, 3L);
            descCuota = cuotaBase.subtract(franja.getMontoBase()).max(BigDecimal.ZERO);
        } else descCuota = descuentoAplicable(eb.getBeneficio(), cuota, cuotaBase);
        BigDecimal matNeta = matriculaBase.subtract(descMatricula).max(BigDecimal.ZERO);
        BigDecimal cuotaNeta = cuotaBase.subtract(descCuota).max(BigDecimal.ZERO);
        BigDecimal total = matNeta.add(cuotaNeta.multiply(BigDecimal.valueOf(6)));
        BigDecimal inicial = matNeta.add(cuotaNeta);
        byte[] bytes = pdfService.generarConstanciaBeca(estudiante.getPersona().getNombres() + " " + estudiante.getPersona().getApellidos(),
                estudiante.getCarnet(), u.carrera().getNombreCarrera(), u.sede().getNombreSede(), ciclo.getCodigoCiclo(),
                eb.getBeneficio().getBeneficio(), matriculaBase, descMatricula, matNeta, cuotaBase, descCuota,
                cuotaNeta, total, inicial);
        return new ConstanciaPdf("constancia-beca-" + estudiante.getCarnet() + ".pdf", bytes);
    }

    private BecadoResumenDTO resumen(EstudianteBeneficio eb) {
        Estudiante e = eb.getEstudiante(); Beneficio b = eb.getBeneficio(); Ubicacion u = ubicacion(e);
        BigDecimal cum = calcularCum(e.getIdEstudiante());
        String cumplimiento = cum == null ? "PRIMER_CICLO" : b.getCumMinimo() != null && cum.compareTo(b.getCumMinimo()) < 0 ? "BAJO_MINIMO" : "CUMPLE";
        Ciclo ciclo = cicloActual(); List<CargoEstudiante> cargosCiclo = ciclo == null ? List.of() : cargosEstudianteCiclo(e.getIdEstudiante(), ciclo);
        List<CargoEstudiante> vinculados = cargosCiclo.stream().filter(c -> c.getEstudianteBeneficio() != null
                && Objects.equals(c.getEstudianteBeneficio().getIdEstudianteBeneficio(), eb.getIdEstudianteBeneficio())).toList();
        BigDecimal subsidio = vinculados.stream().map(CargoEstudiante::getMontoDescuento).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        List<CargoEstudiante> pendientes = cargosCiclo.stream().filter(this::pendiente).toList();
        int cuotasPendientes = (int) pendientes.stream().filter(this::esCuota).count();
        BigDecimal saldo = pendientes.stream().map(CargoEstudiante::getMontoTotal).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        String aprobadoPor = eb.getUsuarioAprueba() == null ? null : eb.getUsuarioAprueba().getPersona().getNombres() + " " + eb.getUsuarioAprueba().getPersona().getApellidos();
        return new BecadoResumenDTO(eb.getIdEstudianteBeneficio(), e.getIdEstudiante(), e.getCarnet(),
                e.getPersona().getNombres() + " " + e.getPersona().getApellidos(),
                e.getUsuario() == null ? null : e.getUsuario().getCorreoInstitucional(),
                u.carrera().getIdCarrera(), u.carrera().getNombreCarrera(), u.sede().getIdSede(), u.sede().getNombreSede(),
                b.getIdBeneficio(), b.getBeneficio(), b.getPorcentaje(), b.getMonto(), b.getCumMinimo(), cum, cumplimiento,
                eb.getEstadoBeneficioEstudiante().getIdEstadoBeneficioEstudiante(),
                eb.getEstadoBeneficioEstudiante().getEstadoBeneficioEstudiante(), eb.getFechaSolicitud(), b.getFechaFin(),
                aprobadoPor, subsidio, cuotasPendientes, saldo);
    }

    private BecadoDetalleDTO.CicloResumen cicloResumen(Ciclo ciclo, List<Inscripcion> ins) {
        BigDecimal uvAprobadas = BigDecimal.ZERO, sumaPonderada = BigDecimal.ZERO, sumaUvNotas = BigDecimal.ZERO;
        int cursadas = 0;
        for (Inscripcion i : ins) {
            BigDecimal nota = notaFinal(i); if (nota == null) continue;
            cursadas++;
            BigDecimal uv = i.getGrupo().getMateria().getUnidadesValorativas();
            if (nota.compareTo(BigDecimal.valueOf(6)) >= 0) uvAprobadas = uvAprobadas.add(uv);
            sumaPonderada = sumaPonderada.add(nota.multiply(uv)); sumaUvNotas = sumaUvNotas.add(uv);
        }
        BigDecimal promedio = sumaUvNotas.signum() == 0 ? null : sumaPonderada.divide(sumaUvNotas, 2, RoundingMode.HALF_UP);
        return new BecadoDetalleDTO.CicloResumen(ciclo.getCodigoCiclo(), cursadas, uvAprobadas.setScale(2, RoundingMode.HALF_UP), promedio);
    }

    private BigDecimal calcularCum(Long idEstudiante) {
        List<Inscripcion> rows = inscripciones.findAllByEstudianteId(idEstudiante);
        BigDecimal weighted = BigDecimal.ZERO, uvTotal = BigDecimal.ZERO;
        for (Inscripcion i : rows) {
            if (i.getGrupo().getCiclo().getEstadoCiclo().getIdEstadoCiclo() != 3L) continue;
            BigDecimal nota = notaFinal(i); if (nota == null) continue;
            BigDecimal uv = i.getGrupo().getMateria().getUnidadesValorativas();
            weighted = weighted.add(nota.multiply(uv)); uvTotal = uvTotal.add(uv);
        }
        return uvTotal.signum() == 0 ? null : weighted.divide(uvTotal, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal notaFinal(Inscripcion i) {
        List<Calificacion> grades = calificaciones.findByInscripcionIdInscripcion(i.getIdInscripcion()).stream()
                .filter(c -> c.getNota() != null && c.getEstadoCalificacion() != null
                        && normalizar(c.getEstadoCalificacion().getEstadoCalificacion()).contains("PUBLICADA"))
                .toList();
        if (grades.isEmpty()) return null;
        Map<String, List<Calificacion>> components = grades.stream().collect(Collectors.groupingBy(c -> {
            PeriodoEvaluacion pe = c.getEvaluacion().getPeriodoEvaluacion();
            return (pe == null ? "0" : pe.getIdPeriodoEvaluacion().toString()) + ":" + c.getEvaluacion().getTipoEvaluacion().getIdTipoEvaluacion();
        }));
        BigDecimal weighted = BigDecimal.ZERO, weightTotal = BigDecimal.ZERO;
        for (List<Calificacion> component : components.values()) {
            Calificacion first = component.get(0); PeriodoEvaluacion pe = first.getEvaluacion().getPeriodoEvaluacion();
            BigDecimal periodWeight = pe == null ? BigDecimal.ONE : pe.getPorcentaje().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
            BigDecimal componentWeight = BigDecimal.ONE;
            if (pe != null) componentWeight = tiposPeriodo.findByPeriodoEvaluacionIdPeriodoEvaluacion(pe.getIdPeriodoEvaluacion()).stream()
                    .filter(pt -> Objects.equals(pt.getTipoEvaluacion().getIdTipoEvaluacion(), first.getEvaluacion().getTipoEvaluacion().getIdTipoEvaluacion()))
                    .map(PeriodoTipoEvaluacion::getPorcentaje).findFirst()
                    .map(p -> p.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)).orElse(BigDecimal.ONE);
            BigDecimal weight = periodWeight.multiply(componentWeight);
            BigDecimal avg = component.stream().map(Calificacion::getNota).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(component.size()), 4, RoundingMode.HALF_UP);
            weighted = weighted.add(avg.multiply(weight)); weightTotal = weightTotal.add(weight);
        }
        return weightTotal.signum() == 0 ? null : weighted.divide(weightTotal, 2, RoundingMode.HALF_UP);
    }

    private void aplicarDescuento(CargoEstudiante cargo, EstudianteBeneficio eb) {
        Beneficio beneficio = eb.getBeneficio(); Long idTipo = cargo.getConceptoCobro().getTipoCobro().getIdTipoCobro();
        BigDecimal descuento;
        if (esFranja(beneficio)) {
            if (!esCuota(cargo) || idTipo != 2L) return;
            Ciclo ciclo = cargo.getMatricula().getCiclo();
            ConceptoCobro normal = conceptosCobro.findByCiclo_IdCicloAndTipoCobro_IdTipoCobroAndActivoTrue(ciclo.getIdCiclo(), 2L).orElse(null);
            ConceptoCobro franja = conceptosCobro.findByCiclo_IdCicloAndTipoCobro_IdTipoCobroAndActivoTrue(ciclo.getIdCiclo(), 3L).orElse(null);
            if (normal == null || franja == null) return;
            descuento = normal.getMontoBase().subtract(franja.getMontoBase()).max(BigDecimal.ZERO);
        } else {
            Set<Long> tipos = beneficiosCobro.findByBeneficio_IdBeneficio(beneficio.getIdBeneficio()).stream()
                    .map(x -> x.getTipoCobro().getIdTipoCobro()).collect(Collectors.toSet());
            if (!tipos.contains(idTipo)) return;
            descuento = calcularDescuento(beneficio, cargo.getMontoBase());
        }
        cargo.setEstudianteBeneficio(eb);
        cargo.setMontoDescuento(descuento);
        cargo.setMontoTotal(cargo.getMontoBase().subtract(descuento).add(cargo.getMontoRecargo()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP));
    }

    private BigDecimal descuentoAplicable(Beneficio b, ConceptoCobro concepto, BigDecimal base) {
        if (esFranja(b)) return BigDecimal.ZERO.setScale(2);
        boolean aplica = beneficiosCobro.findByBeneficio_IdBeneficio(b.getIdBeneficio()).stream()
                .anyMatch(x -> Objects.equals(x.getTipoCobro().getIdTipoCobro(), concepto.getTipoCobro().getIdTipoCobro()));
        return aplica ? calcularDescuento(b, base) : BigDecimal.ZERO.setScale(2);
    }

    private BigDecimal calcularDescuento(Beneficio b, BigDecimal base) {
        BigDecimal d = b.getPorcentaje() != null ? base.multiply(b.getPorcentaje()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : b.getMonto() == null ? BigDecimal.ZERO : b.getMonto();
        return d.max(BigDecimal.ZERO).min(base).setScale(2, RoundingMode.HALF_UP);
    }

    private void quitarDescuento(CargoEstudiante c) {
        c.setMontoDescuento(BigDecimal.ZERO.setScale(2));
        c.setMontoTotal(c.getMontoBase().add(c.getMontoRecargo()).setScale(2, RoundingMode.HALF_UP));
        c.setEstudianteBeneficio(null);
    }

    private List<CargoEstudiante> cargosEstudianteCiclo(Long idEstudiante, Ciclo ciclo) {
        return cargos.findByMatricula_Estudiante_IdEstudianteAndMatricula_Ciclo_IdCiclo(idEstudiante, ciclo.getIdCiclo());
    }
    private boolean pendiente(CargoEstudiante c) { return "PENDIENTE".equalsIgnoreCase(c.getEstadoCargo().getEstadoCargo()); }
    private boolean esCuota(CargoEstudiante c) { String t = normalizar(c.getConceptoCobro().getTipoCobro().getTipoCobro()); return t.contains("CUOTA") || t.contains("MENSUAL"); }
    private boolean esActivo(EstudianteBeneficio eb) { return eb.getEstadoBeneficioEstudiante() != null && normalizar(eb.getEstadoBeneficioEstudiante().getEstadoBeneficioEstudiante()).equals("ACTIVA"); }
    private boolean esFranja(Beneficio b) { return b != null && (Objects.equals(b.getIdBeneficio(), 2L) || normalizar(b.getBeneficio()).contains("FRANJA")); }
    private boolean beneficioVigente(Beneficio b) { LocalDate hoy=LocalDate.now(); return b != null
            && b.getEstadoBeneficio() != null && Boolean.TRUE.equals(b.getEstadoBeneficio().getActivo())
            && (b.getFechaInicio()==null || !hoy.isBefore(b.getFechaInicio()))
            && (b.getFechaFin()==null || !hoy.isAfter(b.getFechaFin())); }
    private String normalizar(String s) { return Normalizer.normalize(s == null ? "" : s.trim().toUpperCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", ""); }
    private Ciclo cicloActual() { return ciclos.findCicloEnCursoPorEstado().orElseGet(() -> ciclos.findCicloActivo().orElse(null)); }
    private EstudianteBeneficio buscar(Long id) { return estudianteBeneficios.findById(id).orElseThrow(() -> new IllegalArgumentException("Registro de beneficio no encontrado.")); }
    private EstadoBeneficioEstudiante estadoActivo() { return estadosBeneficioEstudiante.findAll().stream().filter(s -> normalizar(s.getEstadoBeneficioEstudiante()).equals("ACTIVA")).findFirst().orElseThrow(() -> new IllegalStateException("No está configurado el estado Activa.")); }
    private Ubicacion ubicacion(Estudiante e) {
        EstudianteCarrera ec = trayectorias.findFirstByEstudiante_IdEstudianteOrderByFechaInicioDesc(e.getIdEstudiante())
                .orElseThrow(() -> new IllegalStateException("El estudiante no tiene carrera/sede asociada."));
        return new Ubicacion(ec.getCarreraSede().getCarrera(), ec.getCarreraSede().getSede());
    }
    private boolean coincideBusqueda(BecadoResumenDTO r, String q) {
        if (q == null || q.isBlank()) return true;
        String needle = normalizar(q);
        return normalizar(r.carnet()).contains(needle) || normalizar(r.nombreCompleto()).contains(needle)
                || normalizar(r.correoInstitucional()).contains(needle);
    }
    private Long usuarioAutenticadoId() {
        Object principal = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        try { return principal instanceof Long id ? id : Long.valueOf(principal.toString()); }
        catch (RuntimeException ex) { throw new AccessDeniedException("No se pudo resolver el usuario autenticado."); }
    }
    private ConceptoCobro conceptoTipo(List<ConceptoCobro> conceptos, Long idTipo) {
        return conceptos.stream().filter(c -> Objects.equals(c.getTipoCobro().getIdTipoCobro(), idTipo)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Falta configurar arancel activo tipo " + idTipo + " para el ciclo."));
    }
    private ConceptoCobro conceptoNivel(List<ConceptoCobro> concepts, String carrera, boolean matricula) {
        String n = normalizar(carrera);
        Set<String> kws = Arrays.stream(n.split("[^A-Z0-9]+" )).filter(w -> w.length()>3).collect(Collectors.toSet());
        return concepts.stream().filter(c -> {
            String t=normalizar(c.getTipoCobro().getTipoCobro());
            return (t.contains("MAESTRIA") || t.contains("POSGRADO")) && (matricula ? t.contains("MATRICULA") : t.contains("CUOTA"));
        }).sorted(Comparator.<ConceptoCobro>comparingInt(c -> (int) kws.stream().filter(normalizar(c.getTipoCobro().getTipoCobro())::contains).count()).reversed())
                .findFirst().orElseThrow(() -> new IllegalStateException("No se encontró concepto vigente de posgrado para la carrera."));
    }
    private boolean esPosgrado(String nivel) { String n=normalizar(nivel); return List.of("POSGRADO","MAESTRIA","DOCTORADO","ESPECIALIZACION").stream().anyMatch(n::contains); }
    private record Ubicacion(Carrera carrera, Sede sede) {}
    public record ConstanciaPdf(String filename, byte[] bytes) {}
}
