package com.codice.sra.services;

import com.codice.sra.dtos.NuevoIngresoRequestDTO;
import com.codice.sra.dtos.ArancelesNuevoIngresoDTO;
import com.codice.sra.models.*;
import com.codice.sra.exceptions.GrupoException;
import com.codice.sra.repositories.*;
import com.codice.sra.utils.ValidadorDocumentoUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class NuevoIngresoService {

    private final PersonaRepository personaRepository;
    private final EstudianteRepository estudianteRepository;
    private final EstudianteCarreraRepository estudianteCarreraRepository;
    private final MatriculaRepository matriculaRepository;
    private final InscripcionRepository inscripcionRepository;
    private final CargoEstudianteRepository cargoEstudianteRepository;
    private final ConceptoCobroRepository conceptoCobroRepository;
    private final GrupoRepository grupoRepository;
    private final CicloRepository cicloRepository;
    private final CicloMatriculaValidatorService cicloMatriculaValidatorService;
    private final HorarioRepository horarioRepository;

    private final TipoDocumentoRepository tipoDocumentoRepository;
    private final DistritoRepository distritoRepository;
    private final CarreraSedeRepository carreraSedeRepository;
    private final PensumRepository pensumRepository;
    private final EstadoRegistroPersonaRepository estadoRegistroPersonaRepository;
    private final EstadoMatriculaRepository estadoMatriculaRepository;
    private final EstadoEstudianteRepository estadoEstudianteRepository;
    private final EstadoCargoRepository estadoCargoRepository;
    private final EstadoInscripcionRepository estadoInscripcionRepository;
    private final EstadoMateriaEstudianteRepository estadoMateriaEstudianteRepository;
    private final EstadoTrayectoriaRepository estadoTrayectoriaRepository;

    private final BeneficioRepository beneficioRepository;
    private final BeneficioCobroRepository beneficioCobroRepository;
    private final EstudianteBeneficioRepository estudianteBeneficioRepository;
    private final EstadoBeneficioEstudianteRepository estadoBeneficioEstudianteRepository;

    private final FacturaRepository facturaRepository;
    private final PagoRepository pagoRepository;
    private final MetodoPagoRepository metodoPagoRepository;
    private final EstadoPagoRepository estadoPagoRepository;
    private final EstadoFacturaRepository estadoFacturaRepository;
    private final PagoCargoRepository pagoCargoRepository;
    private final CanalPagoRepository canalPagoRepository;
    private final ComprobantePdfService comprobantePdfService;

    @Transactional(readOnly = true)
    public ArancelesNuevoIngresoDTO verificarAranceles(Long idCarreraSede, Integer tipoBeca) {
        if (idCarreraSede == null) throw new IllegalArgumentException("Debe indicar idCarreraSede.");
        CarreraSede carreraSede = carreraSedeRepository.findById(idCarreraSede)
                .orElseThrow(() -> new IllegalArgumentException("La carrera/sede no existe."));
        Ciclo ciclo = cicloMatriculaValidatorService.resolverCicloHabilParaMatricula().ciclo();
        return calcularAranceles(carreraSede, tipoBeca == null ? 1 : tipoBeca, ciclo).dto();
    }

    private ResumenFinanciero calcularAranceles(CarreraSede carreraSede, int tipoBeca, Ciclo ciclo) {
        String nivelNormalizado = normalizarTexto(carreraSede.getCarrera().getNivel().getNivel());
        boolean posgrado = List.of("POSGRADO", "MAESTRIA", "DOCTORADO", "ESPECIALIZACION")
                .stream().anyMatch(nivelNormalizado::contains);
        boolean pregrado = !posgrado;
        String nivel = posgrado ? "POSGRADO" : "PREGRADO";

        List<ConceptoCobro> conceptos = conceptoCobroRepository.findByCiclo_IdCicloAndActivoTrue(ciclo.getIdCiclo());

        ConceptoCobro matricula;
        ConceptoCobro cuota;
        ConceptoCobro cuotaFranja = null;
        if (pregrado) {
            matricula = conceptos.stream().filter(c -> c.getTipoCobro().getIdTipoCobro() == 1L).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Falta configurar Matrícula de Pregrado activa para el ciclo " + ciclo.getCodigoCiclo() + "."));
            cuota = conceptos.stream().filter(c -> c.getTipoCobro().getIdTipoCobro() == 2L).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Falta configurar Cuota Mensual de Pregrado activa para el ciclo " + ciclo.getCodigoCiclo() + "."));
            if (tipoBeca == 2) cuotaFranja = conceptos.stream().filter(c -> c.getTipoCobro().getIdTipoCobro() == 3L).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Falta configurar Cuota Mensual Franja Becaria activa para el ciclo " + ciclo.getCodigoCiclo() + "."));
        } else {
            String nombreCarrera = normalizarTexto(carreraSede.getCarrera().getNombreCarrera());
            matricula = seleccionarArancelPosgrado(conceptos, nombreCarrera, true)
                    .orElseThrow(() -> new IllegalStateException("Falta configurar Matrícula de Maestría/Posgrado activa para el ciclo " + ciclo.getCodigoCiclo() + "."));
            cuota = seleccionarArancelPosgrado(conceptos, nombreCarrera, false)
                    .orElseThrow(() -> new IllegalStateException("Falta configurar Cuota de Maestría/Posgrado activa para el ciclo " + ciclo.getCodigoCiclo() + "."));
        }
        if (matricula.getMontoBase() == null || cuota.getMontoBase() == null || matricula.getMontoBase().signum() < 0 || cuota.getMontoBase().signum() < 0)
            throw new IllegalStateException("Los aranceles activos no pueden tener montos nulos o negativos.");

        Beneficio beneficio = null;
        java.util.Set<Long> tiposCubiertos = new java.util.HashSet<>();
        if (tipoBeca > 1) {
            beneficio = beneficioRepository.findById((long) tipoBeca)
                    .orElseThrow(() -> new IllegalArgumentException("El beneficio " + tipoBeca + " no existe."));
            if (beneficio.getEstadoBeneficio() == null || !Boolean.TRUE.equals(beneficio.getEstadoBeneficio().getActivo())
                    || (beneficio.getFechaInicio() != null && LocalDate.now().isBefore(beneficio.getFechaInicio()))
                    || (beneficio.getFechaFin() != null && LocalDate.now().isAfter(beneficio.getFechaFin())))
                throw new IllegalArgumentException("El beneficio seleccionado no está activo o vigente.");
            tiposCubiertos.addAll(beneficioCobroRepository.findByBeneficio_IdBeneficio(beneficio.getIdBeneficio()).stream()
                    .map(bc -> bc.getTipoCobro().getIdTipoCobro()).toList());
            if (tipoBeca != 2 && tiposCubiertos.isEmpty())
                throw new IllegalStateException("El beneficio no tiene conceptos asociados en beneficios_cobro.");
        }
        if (tipoBeca == 2) {
            tiposCubiertos.clear();
            tiposCubiertos.add(cuota.getTipoCobro().getIdTipoCobro());
        }

        BigDecimal matriculaBase = money(matricula.getMontoBase());
        BigDecimal cuotaBase = money(cuota.getMontoBase());
        BigDecimal descuentoMatricula = BigDecimal.ZERO.setScale(2);
        BigDecimal descuentoCuota = BigDecimal.ZERO.setScale(2);
        if (tipoBeca == 2) {
            BigDecimal franja = money(cuotaFranja.getMontoBase());
            if (franja.signum() < 0 || franja.compareTo(cuotaBase) > 0)
                throw new IllegalStateException("La cuota de franja becaria debe estar entre cero y la cuota mensual de pregrado.");
            descuentoCuota = cuotaBase.subtract(franja).setScale(2, RoundingMode.HALF_UP);
        } else if (beneficio != null) {
            if (tiposCubiertos.contains(matricula.getTipoCobro().getIdTipoCobro())) descuentoMatricula = descuento(beneficio, matriculaBase);
            if (tiposCubiertos.contains(cuota.getTipoCobro().getIdTipoCobro())) descuentoCuota = descuento(beneficio, cuotaBase);
        }
        BigDecimal cuotaNeta = cuotaBase.subtract(descuentoCuota).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = matriculaBase.subtract(descuentoMatricula).max(BigDecimal.ZERO)
                .add(cuotaNeta.multiply(BigDecimal.valueOf(6))).setScale(2, RoundingMode.HALF_UP);
        BigDecimal inicial = matriculaBase.subtract(descuentoMatricula).max(BigDecimal.ZERO).add(cuotaNeta).setScale(2, RoundingMode.HALF_UP);
        return new ResumenFinanciero(ciclo, carreraSede, nivel, tipoBeca, beneficio, matricula, cuota,
                matriculaBase, descuentoMatricula, cuotaBase, descuentoCuota, cuotaNeta, total, inicial, tiposCubiertos);
    }

    private java.util.Optional<ConceptoCobro> seleccionarArancelPosgrado(List<ConceptoCobro> conceptos,
                                                                         String nombreCarrera,
                                                                         boolean esMatricula) {
        java.util.Set<String> palabrasCarrera = java.util.Arrays.stream(nombreCarrera.split("[^A-Z0-9]+"))
                .filter(p -> p.length() > 3)
                .filter(p -> !java.util.Set.of("CARRERA", "MAESTRIA", "POSGRADO", "DOCTORADO", "ESPECIALIZACION").contains(p))
                .collect(java.util.stream.Collectors.toSet());
        return conceptos.stream().filter(c -> {
                    String tipo = normalizarTexto(c.getTipoCobro().getTipoCobro());
                    boolean nivelPosgrado = tipo.contains("MAESTRIA") || tipo.contains("POSGRADO");
                    return nivelPosgrado && (esMatricula
                            ? tipo.contains("MATRICULA")
                            : tipo.contains("CUOTA"));
                })
                .sorted(java.util.Comparator.<ConceptoCobro>comparingInt(c -> {
                    String tipo = normalizarTexto(c.getTipoCobro().getTipoCobro());
                    return (int) palabrasCarrera.stream().filter(tipo::contains).count();
                }).reversed().thenComparing(c -> c.getIdConceptoCobro()))
                .findFirst();
    }

    private String normalizarTexto(String texto) {
        if (texto == null) return "";
        return java.text.Normalizer.normalize(texto.trim().toUpperCase(java.util.Locale.ROOT),
                java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    private BigDecimal descuento(Beneficio beneficio, BigDecimal base) {
        BigDecimal valor = beneficio.getPorcentaje() != null
                ? base.multiply(beneficio.getPorcentaje()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : beneficio.getMonto() == null ? BigDecimal.ZERO : beneficio.getMonto();
        if (valor.signum() < 0) throw new IllegalStateException("El descuento del beneficio no puede ser negativo.");
        return money(valor.min(base));
    }

    private BigDecimal money(BigDecimal amount) { return amount.setScale(2, RoundingMode.HALF_UP); }

    private void validarCargos(List<CargoEstudiante> cargos) {
        for (CargoEstudiante cargo : cargos) {
            BigDecimal base = cargo.getMontoBase(), descuento = cargo.getMontoDescuento(), recargo = cargo.getMontoRecargo();
            if (base == null || descuento == null || recargo == null || base.signum() < 0 || descuento.signum() < 0 || recargo.signum() < 0)
                throw new IllegalStateException("Cargo inválido: montos nulos o negativos.");
            BigDecimal esperado = base.subtract(descuento).add(recargo).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            if (cargo.getMontoTotal() == null || esperado.compareTo(cargo.getMontoTotal()) != 0)
                throw new IllegalStateException("El total del cargo no coincide con base - descuento + recargo.");
        }
    }

    private record ResumenFinanciero(Ciclo ciclo, CarreraSede carreraSede, String nivel, int tipoBeca,
                                     Beneficio beneficio, ConceptoCobro conceptoMatricula, ConceptoCobro conceptoCuota,
                                     BigDecimal matriculaBase, BigDecimal descuentoMatricula,
                                     BigDecimal cuotaBase, BigDecimal descuentoCuota, BigDecimal cuotaNeta,
                                     BigDecimal totalCiclo, BigDecimal pagoInicial, java.util.Set<Long> tiposCubiertos) {
        boolean cubreTipo(Long idTipoCobro) { return beneficio != null && tiposCubiertos.contains(idTipoCobro); }
        ArancelesNuevoIngresoDTO dto() {
            List<ArancelesNuevoIngresoDTO.Cargo> cargos = new ArrayList<>();
            cargos.add(new ArancelesNuevoIngresoDTO.Cargo(conceptoMatricula.getTipoCobro().getIdTipoCobro(),
                    conceptoMatricula.getTipoCobro().getTipoCobro(), 1, matriculaBase, descuentoMatricula,
                    matriculaBase.subtract(descuentoMatricula).max(BigDecimal.ZERO)));
            for (int n=1;n<=6;n++) cargos.add(new ArancelesNuevoIngresoDTO.Cargo(
                    conceptoCuota.getTipoCobro().getIdTipoCobro(), conceptoCuota.getTipoCobro().getTipoCobro(), n,
                    cuotaBase, descuentoCuota, cuotaNeta));
            return new ArancelesNuevoIngresoDTO(ciclo.getIdCiclo(), ciclo.getCodigoCiclo(), carreraSede.getIdCarreraSede(),
                    carreraSede.getCarrera().getNombreCarrera(), nivel, tipoBeca,
                    beneficio == null ? null : beneficio.getIdBeneficio(), beneficio == null ? "Sin beneficio" : beneficio.getBeneficio(),
                    beneficio == null ? null : beneficio.getPorcentaje(), beneficio == null ? null : beneficio.getMonto(),
                    matriculaBase, descuentoMatricula, matriculaBase.subtract(descuentoMatricula).max(BigDecimal.ZERO), cuotaBase, descuentoCuota,
                    cuotaNeta, 6, totalCiclo, pagoInicial, cargos);
        }
    }

    @Transactional
    public Map<String, Object> procesarPreMatricula(NuevoIngresoRequestDTO dto) {

        if (dto.getIdGruposSeleccionados() == null || dto.getIdGruposSeleccionados().isEmpty()) {
            throw new IllegalArgumentException("Debe seleccionar al menos un grupo para matricular.");
        }
        if (dto.getIdSede() == null) throw new IllegalArgumentException("Debe indicar la sede para validar los grupos seleccionados.");

        if (dto.getIdCarreraSede() == null || dto.getIdPensum() == null) {
            throw new IllegalArgumentException("Debes seleccionar una carrera y un pensum.");
        }
        CarreraSede carreraSede = carreraSedeRepository.findById(dto.getIdCarreraSede())
                .orElseThrow(() -> new IllegalArgumentException("La carrera seleccionada no está disponible."));
        if (!java.util.Objects.equals(carreraSede.getSede().getIdSede(), dto.getIdSede())) {
            throw new IllegalArgumentException("La carrera seleccionada no pertenece a la sede del registro.");
        }
        Pensum pensum = pensumRepository.findById(dto.getIdPensum().intValue())
                .orElseThrow(() -> new IllegalArgumentException("El pensum seleccionado no está disponible."));
        if (!java.util.Objects.equals(pensum.getCarrera().getIdCarrera(), carreraSede.getCarrera().getIdCarrera())) {
            throw new IllegalArgumentException("El pensum seleccionado no pertenece a la carrera.");
        }

        Ciclo cicloActivo = cicloMatriculaValidatorService.resolverCicloHabilParaMatricula().ciclo();
        Integer tipoBecaId = dto.getTipoBeca() != null ? dto.getTipoBeca() : 1;
        ResumenFinanciero resumenFinanciero = calcularAranceles(carreraSede, tipoBecaId, cicloActivo);
        List<Grupo> gruposValidados = validarGruposNuevoIngreso(dto, cicloActivo);

        String documento = ValidadorDocumentoUtil.normalizar(dto.getNumeroDocumento());
        ValidadorDocumentoUtil.validar(dto.getIdTipoDocumento(), documento);

        Persona persona;
        if (dto.getIdPersona() != null) {
            persona = personaRepository.findById(dto.getIdPersona())
                    .orElseThrow(() -> new RuntimeException("Persona no encontrada."));
        } else {
            persona = new Persona();
            persona.setFechaRegistro(OffsetDateTime.now());
        }

        persona.setTipoDocumento(tipoDocumentoRepository.findById(dto.getIdTipoDocumento()).orElseThrow());
        persona.setNumeroDocumento(documento);
        persona.setNombres(dto.getNombres());
        persona.setApellidos(dto.getApellidos());
        persona.setFechaNacimiento(dto.getFechaNacimiento());
        persona.setSexo(dto.getSexo());
        persona.setTelefono(dto.getTelefono());
        persona.setCorreoPersonal(dto.getCorreoPersonal());
        persona.setDistrito(distritoRepository.findById(dto.getIdDistrito()).orElseThrow());
        persona.setDireccion(dto.getDireccion());
        persona.setEstadoRegistro(estadoRegistroPersonaRepository.findById(1L).orElseThrow());
        persona = personaRepository.save(persona);

        Estudiante estudiante = new Estudiante();
        estudiante.setPersona(persona);
        estudiante.setUsuario(null);
        estudiante.setFechaIngreso(LocalDate.now());
        estudiante.setCarnet(generarCarnet(persona.getNombres(), persona.getApellidos(), cicloActivo.getAnio()));
        estudiante.setEstadoEstudiante(estadoEstudianteRepository.findById(1L).orElseThrow());
        estudiante = estudianteRepository.save(estudiante);

        EstudianteCarrera trayectoria = new EstudianteCarrera();
        trayectoria.setEstudiante(estudiante);
        trayectoria.setCarreraSede(carreraSede);
        trayectoria.setPensum(pensum);
        trayectoria.setFechaInicio(LocalDate.now());
        trayectoria.setEstadoTrayectoria(estadoTrayectoriaRepository.findById(1L).orElseThrow());
        trayectoria = estudianteCarreraRepository.save(trayectoria);

        Matricula matricula = new Matricula();
        matricula.setEstudiante(estudiante);
        matricula.setEstudianteCarrera(trayectoria);
        matricula.setCiclo(cicloActivo);
        matricula.setFechaMatricula(LocalDateTime.now());
        matricula.setEstadoMatricula(estadoMatriculaRepository.findById(1L).orElseThrow());
        matricula = matriculaRepository.save(matricula);

        for (Grupo grupo : gruposValidados) {

            Inscripcion inscripcion = new Inscripcion();
            inscripcion.setMatricula(matricula);
            inscripcion.setGrupo(grupo);
            inscripcion.setFechaInscripcion(LocalDateTime.now());
            inscripcion.setEstadoInscripcion(estadoInscripcionRepository.findById(1L).orElseThrow());
            inscripcion.setEstadoMateria(estadoMateriaEstudianteRepository.findById(1L).orElseThrow());
            inscripcionRepository.save(inscripcion);
        }

        // =====================================================================
        // LÓGICA FINANCIERA
        // =====================================================================
        Beneficio beneficioSeleccionado = resumenFinanciero.beneficio();
        EstudianteBeneficio vinculoBeneficio = null;
        if (beneficioSeleccionado != null) {
            vinculoBeneficio = new EstudianteBeneficio();
            vinculoBeneficio.setEstudiante(estudiante);
            vinculoBeneficio.setBeneficio(beneficioSeleccionado);
            vinculoBeneficio.setEstadoBeneficioEstudiante(estadoBeneficioEstudianteRepository.findById(1L).orElseThrow());
            vinculoBeneficio.setFechaSolicitud(LocalDateTime.now());
            vinculoBeneficio = estudianteBeneficioRepository.save(vinculoBeneficio);
        }
        ConceptoCobro conceptoMatriculaFinal = resumenFinanciero.conceptoMatricula();
        ConceptoCobro conceptoCuotaFinal = resumenFinanciero.conceptoCuota();

        int mesInicio = (cicloActivo.getNumeroCiclo() != null && cicloActivo.getNumeroCiclo() == 2) ? 7 : 1;
        int anioCiclo = cicloActivo.getAnio() != null ? cicloActivo.getAnio() : LocalDate.now().getYear();

        EstadoCargo estadoPendiente = estadoCargoRepository.findById(1L).orElseThrow();
        EstadoCargo estadoPagado = estadoCargoRepository.findById(2L).orElseThrow();

        List<CargoEstudiante> cargosGenerados = new ArrayList<>();

        // --- 1. GENERAR MATRÍCULA ---
        BigDecimal montoMatriculaBase = resumenFinanciero.matriculaBase();
        BigDecimal descuentoMatricula = resumenFinanciero.descuentoMatricula();

        CargoEstudiante cargoMatricula = new CargoEstudiante();
        cargoMatricula.setMatricula(matricula);
        cargoMatricula.setConceptoCobro(conceptoMatriculaFinal);
        cargoMatricula.setMontoBase(montoMatriculaBase);
        cargoMatricula.setMontoDescuento(descuentoMatricula);
        cargoMatricula.setMontoRecargo(BigDecimal.ZERO);
        cargoMatricula.setMontoTotal(montoMatriculaBase.subtract(descuentoMatricula).max(BigDecimal.ZERO));
        cargoMatricula.setEstudianteBeneficio(resumenFinanciero.cubreTipo(conceptoMatriculaFinal.getTipoCobro().getIdTipoCobro()) ? vinculoBeneficio : null);
        cargoMatricula.setFechaGeneracion(LocalDateTime.now());
        cargoMatricula.setNumeroCuota(1);
        cargoMatricula.setFechaVencimiento(LocalDate.now().plusDays(3));
        cargoMatricula.setEstadoCargo(tipoBecaId == 3 ? estadoPagado : estadoPendiente);
        cargosGenerados.add(cargoMatricula);

        // --- 2. GENERAR CUOTAS ---
        BigDecimal montoCuotaBase = resumenFinanciero.cuotaBase();

        for (int numCuota = 1; numCuota <= 6; numCuota++) {
            BigDecimal descuentoCuota = resumenFinanciero.descuentoCuota();

            BigDecimal montoTotal = montoCuotaBase.subtract(descuentoCuota).max(BigDecimal.ZERO);

            CargoEstudiante cargoCuota = new CargoEstudiante();
            cargoCuota.setMatricula(matricula);
            cargoCuota.setConceptoCobro(conceptoCuotaFinal);
            cargoCuota.setMontoBase(montoCuotaBase);
            cargoCuota.setMontoDescuento(descuentoCuota);
            cargoCuota.setMontoRecargo(BigDecimal.ZERO);
            cargoCuota.setMontoTotal(montoTotal);
            cargoCuota.setEstudianteBeneficio(resumenFinanciero.cubreTipo(conceptoCuotaFinal.getTipoCobro().getIdTipoCobro()) ? vinculoBeneficio : null);
            cargoCuota.setFechaGeneracion(LocalDateTime.now());
            cargoCuota.setNumeroCuota(numCuota);
            int mesActual = mesInicio + (numCuota - 1);
            cargoCuota.setFechaVencimiento(LocalDate.of(anioCiclo, mesActual, 15));
            cargoCuota.setEstadoCargo(tipoBecaId == 3 ? estadoPagado : estadoPendiente);

            cargosGenerados.add(cargoCuota);
        }

        validarCargos(cargosGenerados);
        BigDecimal totalCargos = cargosGenerados.stream().map(CargoEstudiante::getMontoTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        if (totalCargos.compareTo(resumenFinanciero.totalCiclo()) != 0)
            throw new IllegalStateException("El total de cargos no coincide con el resumen financiero calculado.");
        boolean becaCubreTodo = tipoBecaId > 1 && totalCargos.signum() == 0;
        cargosGenerados.forEach(c -> c.setEstadoCargo(becaCubreTodo ? estadoPagado : estadoPendiente));
        cargoEstudianteRepository.saveAll(cargosGenerados);

        // =====================================================================
        // SI ES BECA COMPLETA (100%), GENERAMOS LA FACTURA CON MERMANTE
        // =====================================================================
        if (becaCubreTodo) {
            EstadoEstudiante estadoActivo = estadoEstudianteRepository.findById(2L)
                    .orElseThrow(() -> new RuntimeException("Estado ACTIVO no configurado"));
            estudiante.setEstadoEstudiante(estadoActivo);
            estudianteRepository.save(estudiante);

            EstadoMatricula estadoMatriculado = estadoMatriculaRepository.findById(2L)
                    .orElseThrow(() -> new RuntimeException("Estado MATRICULADO no configurado"));
            matricula.setEstadoMatricula(estadoMatriculado);
            matriculaRepository.save(matricula);

            BigDecimal montoTotalCubierto = cargosGenerados.stream()
                    .map(CargoEstudiante::getMontoBase)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            MetodoPago metodoPago = metodoPagoRepository.findById(1L).orElseThrow();
            EstadoPago estadoAprobado = estadoPagoRepository.findById(2L).orElseThrow();

            Pago pagoBeca = new Pago();
            pagoBeca.setMontoPagado(montoTotalCubierto);
            pagoBeca.setFechaPago(LocalDateTime.now());
            pagoBeca.setReferencia("BECA-UMA-" + System.currentTimeMillis());
            pagoBeca.setEstudiante(estudiante);
            pagoBeca.setMetodoPago(metodoPago);
            pagoBeca.setEstadoPago(estadoAprobado);

            CanalPago canal = new CanalPago();
            canal.setIdCanalPago(1L);
            pagoBeca.setCanalPago(canal);

            pagoBeca = pagoRepository.save(pagoBeca);

            for (CargoEstudiante cargo : cargosGenerados) {
                PagoCargo pc = new PagoCargo();
                pc.setPago(pagoBeca);
                pc.setCargo(cargo);
                pc.setMontoAplicado(cargo.getMontoBase());
                pagoCargoRepository.save(pc);
            }

            Factura factura = new Factura();
            factura.setPago(pagoBeca);
            factura.setNumeroFactura("FAC-BECA-" + System.currentTimeMillis());
            factura.setFechaEmision(LocalDateTime.now());
            factura.setNombreReceptor(persona.getNombres() + " " + persona.getApellidos());
            factura.setCorreoReceptor(persona.getCorreoPersonal() != null ? persona.getCorreoPersonal() : "sin-correo@uma.edu.sv");
            factura.setDocumentoReceptor(persona.getNumeroDocumento());
            factura.setDireccionReceptor(persona.getDireccion() != null ? persona.getDireccion() : "Santa Ana");

            factura.setSubtotal(montoTotalCubierto);
            factura.setDescuento(montoTotalCubierto);
            factura.setRecargo(BigDecimal.ZERO);
            factura.setTotal(BigDecimal.ZERO);

            EstadoFactura estadoFactura = estadoFacturaRepository.findById(1L).orElseThrow();
            factura.setEstadoFactura(estadoFactura);

            facturaRepository.save(factura);
        }

        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("mensaje", "Pre-matrícula generada con éxito.");
        respuesta.put("resumenAranceles", resumenFinanciero.dto());
        if (beneficioSeleccionado != null) {
            byte[] pdf = comprobantePdfService.generarConstanciaBeca(persona.getNombres() + " " + persona.getApellidos(),
                    estudiante.getCarnet(), carreraSede.getCarrera().getNombreCarrera(),
                    "Sede " + carreraSede.getSede().getIdSede(), cicloActivo.getCodigoCiclo(),
                    beneficioSeleccionado.getBeneficio(), resumenFinanciero.matriculaBase(),
                    resumenFinanciero.descuentoMatricula(), resumenFinanciero.matriculaBase().subtract(resumenFinanciero.descuentoMatricula()).max(BigDecimal.ZERO),
                    resumenFinanciero.cuotaBase(), resumenFinanciero.descuentoCuota(),
                    resumenFinanciero.cuotaNeta(), totalCargos, resumenFinanciero.pagoInicial());
            respuesta.put("comprobantePdf", java.util.Base64.getEncoder().encodeToString(pdf));
            respuesta.put("comprobantePdfFormato", "base64");
        }

        if (becaCubreTodo) {
            respuesta.put("instrucciones", "Beca Institucional aplicada. El estudiante ha sido activado automáticamente y su factura con el mermante ha sido emitida.");
        } else {
            respuesta.put("instrucciones", "Presente su documento en Colectaduría para procesar el pago.");
        }

        return respuesta;
    }

    private List<Grupo> validarGruposNuevoIngreso(NuevoIngresoRequestDTO dto, Ciclo ciclo) {
        if (new java.util.HashSet<>(dto.getIdGruposSeleccionados()).size() != dto.getIdGruposSeleccionados().size())
            throw new IllegalArgumentException("La selección contiene grupos duplicados.");
        if (dto.getIdGruposSeleccionados().stream().anyMatch(java.util.Objects::isNull))
            throw new IllegalArgumentException("Los identificadores de grupo no pueden ser nulos.");
        List<Grupo> grupos = new ArrayList<>();
        java.util.Set<Long> materias = new java.util.HashSet<>();
        for (Long id : dto.getIdGruposSeleccionados().stream().sorted().toList()) {
            Grupo g = grupoRepository.findByIdWithLock(id)
                    .orElseThrow(() -> new IllegalArgumentException("Grupo " + id + " no encontrado."));
            if (!java.util.Objects.equals(g.getCiclo().getIdCiclo(), ciclo.getIdCiclo()))
                throw GrupoException.reglaNegocio("El grupo " + g.getCodigoGrupo() + " pertenece al ciclo " + g.getCiclo().getCodigoCiclo()
                        + ", no al ciclo habilitado " + ciclo.getCodigoCiclo() + ".");
            if (dto.getIdSede() != null && !java.util.Objects.equals(g.getSede().getIdSede(), dto.getIdSede()))
                throw GrupoException.reglaNegocio("El grupo " + g.getCodigoGrupo() + " no pertenece a la sede seleccionada.");
            if (g.getEstadoGrupo() == null || g.getEstadoGrupo().getIdEstadoGrupo() != 1L)
                throw GrupoException.reglaNegocio("El grupo " + g.getCodigoGrupo() + " no está ABIERTO.");
            if (!materias.add(g.getMateria().getIdMateria()))
                throw GrupoException.reglaNegocio("La selección contiene más de un grupo para " + g.getMateria().getNombreMateria() + ".");
            if (inscripcionRepository.countInscripcionesActivasPorGrupo(g.getIdGrupo()) >= g.getCupoMaximo())
                throw GrupoException.reglaNegocio("El grupo " + g.getCodigoGrupo() + " no tiene cupos disponibles.");
            grupos.add(g);
        }
        for (int i = 0; i < grupos.size(); i++) {
            for (int j = i + 1; j < grupos.size(); j++) {
                Grupo a = grupos.get(i), b = grupos.get(j);
                for (com.codice.sra.models.Horario ha : horarioRepository.findByGrupo_IdGrupo(a.getIdGrupo())) {
                    for (com.codice.sra.models.Horario hb : horarioRepository.findByGrupo_IdGrupo(b.getIdGrupo())) {
                        if (java.util.Objects.equals(ha.getDia().getIdDia(), hb.getDia().getIdDia())
                                && ha.getHoraInicio().isBefore(hb.getHoraFin())
                                && hb.getHoraInicio().isBefore(ha.getHoraFin()))
                            throw GrupoException.reglaNegocio("Choque de horario entre " + a.getCodigoGrupo() + " (" + a.getMateria().getNombreMateria()
                                    + ") y " + b.getCodigoGrupo() + " (" + b.getMateria().getNombreMateria() + ") el " + ha.getDia().getDia()
                                    + " de " + ha.getHoraInicio() + " a " + ha.getHoraFin() + ".");
                    }
                }
            }
        }
        return grupos;
    }

    private BigDecimal calcularDescuento(BigDecimal porcentaje, BigDecimal montoFijo, BigDecimal montoBase) {
        BigDecimal descuento = BigDecimal.ZERO;
        if (porcentaje != null && porcentaje.compareTo(BigDecimal.ZERO) > 0) {
            descuento = montoBase.multiply(porcentaje).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        } else if (montoFijo != null && montoFijo.compareTo(BigDecimal.ZERO) > 0) {
            descuento = montoFijo;
        }
        if (descuento.compareTo(montoBase) > 0) descuento = montoBase;
        return descuento;
    }

    private String generarCarnet(String nombres, String apellidos, int anio) {
        String inicialApellido = apellidos != null && !apellidos.isEmpty() ? apellidos.substring(0, 1).toUpperCase() : "X";
        String inicialNombre = nombres != null && !nombres.isEmpty() ? nombres.substring(0, 1).toUpperCase() : "X";
        long correlativo = estudianteRepository.count() + 1;
        String numeroFormateado = String.format("%04d", correlativo);
        String anioCorto = String.valueOf(anio).substring(2);
        return inicialApellido + inicialNombre + anioCorto + numeroFormateado;
    }
}
