package com.codice.sra.services;

import com.codice.sra.models.Calificacion;
import com.codice.sra.models.EstadoCalificacion;
import com.codice.sra.models.Evaluacion;
import com.codice.sra.models.Docente;
import com.codice.sra.models.SolicitudCalificacion;
import com.codice.sra.models.EstadoSolicitud;
import com.codice.sra.models.Usuario;
import com.codice.sra.repositories.CalificacionRepository;
import com.codice.sra.repositories.EstadoCalificacionRepository;
import com.codice.sra.repositories.EvaluacionRepository;
import com.codice.sra.repositories.SolicitudCalificacionRepository;
import com.codice.sra.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class EvaluacionService {

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private EvaluacionRepository evaluacionRepository;

    @Autowired
    private CalificacionRepository calificacionRepository;

    @Autowired
    private EstadoCalificacionRepository estadoCalificacionRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private SolicitudCalificacionRepository solicitudCalificacionRepository;

    @Autowired
    private SecurityUtils securityUtils;

    @Autowired
    private AuditoriaService auditoriaService;

    @Transactional
    public void publicarEvaluacion(Long idEvaluacion) {
        Evaluacion evaluacion = evaluacionRepository.findById(idEvaluacion)
                .orElseThrow(() -> new RuntimeException("Evaluación no encontrada"));

        Long idUsuario = securityUtils.obtenerIdUsuarioAutenticado();
        if (evaluacion.getGrupo().getDocente().getUsuario() == null
                || !idUsuario.equals(evaluacion.getGrupo().getDocente().getUsuario().getIdUsuario()))
            throw new RuntimeException("No tiene autorización para publicar notas de este grupo.");

        EstadoCalificacion estadoPublicada = estadoCalificacionRepository.findByEstadoCalificacion("PUBLICADA")
                .orElseThrow(() -> new RuntimeException("Estado PUBLICADA no encontrado"));

        List<Calificacion> calificaciones = calificacionRepository.findByEvaluacionIdEvaluacion(idEvaluacion);

        LocalDateTime ahora = LocalDateTime.now();

        boolean enVentana = evaluacion.getFechaInicio() != null && evaluacion.getFechaFin() != null
                && !ahora.isBefore(evaluacion.getFechaInicio()) && !ahora.isAfter(evaluacion.getFechaFin());
        List<Calificacion> borradoresConNota = calificaciones.stream()
                .filter(c -> c.getNota() != null)
                .filter(c -> c.getEstadoCalificacion() == null
                        || !"PUBLICADA".equalsIgnoreCase(c.getEstadoCalificacion().getEstadoCalificacion()))
                .toList();

        List<Calificacion> elegibles = enVentana ? borradoresConNota : borradoresConNota.stream()
                .filter(c -> solicitudAprobadaVigente(c, ahora))
                .toList();
        if (!enVentana && elegibles.isEmpty())
            throw new IllegalStateException("No hay calificaciones en borrador con una solicitud aprobada vigente (48h) para publicar.");

        for (Calificacion calificacion : elegibles) {
            calificacion.setEstadoCalificacion(estadoPublicada);
            calificacion.setFechaPublicacion(ahora);

            if (!enVentana) {
                auditoriaService.registrarEvento("PUBLICACION_NOTA_SOLICITUD_APROBADA", "calificaciones",
                        calificacion.getIdCalificacion(), "Calificación publicada fuera de la ventana ordinaria mediante solicitud aprobada vigente.");
            }

            String correo = calificacion.getInscripcion().getMatricula().getEstudiante().getPersona().getCorreoPersonal();

            if (correo != null && !correo.trim().isEmpty()) {
                String nombreEstudiante = calificacion.getInscripcion().getMatricula().getEstudiante().getPersona().getNombres();
                String materia = evaluacion.getGrupo().getMateria().getNombreMateria();
                String nombreEval = evaluacion.getTipoEvaluacion().getTipoEvaluacion() + " " + evaluacion.getNumeroEvaluacion();
                String notaDura = calificacion.getNota() != null ? calificacion.getNota().toString() : "0.0";
                emailService.enviarNotificacionNota(correo, nombreEstudiante, materia, nombreEval, notaDura);
            }
        }

        calificacionRepository.saveAll(elegibles);
    }

    @Transactional(readOnly = true)
    public List<SolicitudGrupoDTO> listarSolicitudes(String estadoFiltro) {
        String filtro = estadoFiltro == null ? "TODAS" : estadoFiltro.trim().toUpperCase(Locale.ROOT);
        if (!List.of("TODAS", "PENDIENTE", "APROBADA", "RECHAZADA").contains(filtro))
            throw new IllegalArgumentException("Filtro de estado no válido.");
        Map<Long, List<SolicitudCalificacion>> porEvaluacion = solicitudCalificacionRepository.findAll().stream()
                .filter(s -> "TODAS".equals(filtro) || filtro.equalsIgnoreCase(s.getEstadoSolicitud().getEstadoSolicitud()))
                .collect(Collectors.groupingBy(s -> s.getCalificacion().getEvaluacion().getIdEvaluacion(), LinkedHashMap::new, Collectors.toList()));
        List<SolicitudGrupoDTO> resultado = new ArrayList<>();
        porEvaluacion.values().forEach(solicitudes -> {
            if (solicitudes.isEmpty()) return;
            SolicitudCalificacion primera = solicitudes.get(0);
            Evaluacion ev = primera.getCalificacion().getEvaluacion();
            var docente = ev.getGrupo().getDocente();
            var materia = ev.getGrupo().getMateria();
            var ciclo = ev.getGrupo().getCiclo();
            List<DetalleSolicitudDTO> detalles = solicitudes.stream().map(s -> {
                var estudiante = s.getCalificacion().getInscripcion().getMatricula().getEstudiante();
                return new DetalleSolicitudDTO(s.getIdSolicitud(), s.getCalificacion().getInscripcion().getIdInscripcion(),
                        estudiante.getCarnet(), estudiante.getPersona().getNombres() + " " + estudiante.getPersona().getApellidos(),
                        s.getCalificacion().getNota(), s.getEstadoSolicitud().getEstadoSolicitud().toUpperCase(Locale.ROOT),
                        s.getRespuesta(), s.getFechaRespuesta());
            }).toList();
            resultado.add(new SolicitudGrupoDTO(ev.getIdEvaluacion(),
                    docente.getPersona().getNombres() + " " + docente.getPersona().getApellidos(),
                    docente.getUsuario() == null ? null : docente.getUsuario().getCorreoInstitucional(),
                    materia.getCodigoMateria(), materia.getNombreMateria(), ev.getGrupo().getCodigoGrupo(),
                    ciclo.getIdCiclo(), ciclo.getCodigoCiclo(), ev.getTipoEvaluacion().getTipoEvaluacion(),
                    ev.getNumeroEvaluacion(), ev.getFechaFin(), primera.getFechaSolicitud(), primera.getMotivo(), detalles));
        });
        return resultado;
    }

    @Transactional
    public void resolverSolicitudes(List<Long> idsSolicitudes, boolean aprobada, String observacion) {
        if (idsSolicitudes == null || idsSolicitudes.isEmpty() || observacion == null || observacion.trim().length() < 5)
            throw new IllegalArgumentException("Debe seleccionar solicitudes y escribir una observación de al menos 5 caracteres.");
        if (idsSolicitudes.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("Los identificadores de solicitud no pueden ser nulos.");
        List<Long> ids = idsSolicitudes.stream().distinct().toList();
        List<SolicitudCalificacion> seleccionadas = solicitudCalificacionRepository.findAllById(ids);
        if (seleccionadas.size() != ids.size())
            throw new IllegalArgumentException("Una o más solicitudes no existen.");
        if (seleccionadas.stream().anyMatch(s -> !"PENDIENTE".equalsIgnoreCase(s.getEstadoSolicitud().getEstadoSolicitud())))
            throw new IllegalStateException("Solo se pueden resolver solicitudes pendientes.");

        String nombreEstado = aprobada ? "APROBADA" : "RECHAZADA";
        EstadoSolicitud estado = entityManager.createQuery(
                "select e from EstadoSolicitud e where upper(e.estadoSolicitud) = :nombre", EstadoSolicitud.class)
                .setParameter("nombre", nombreEstado).getSingleResult();
        Long idUsuario = securityUtils.obtenerIdUsuarioAutenticado();
        Usuario autorizador = entityManager.getReference(Usuario.class, idUsuario);
        LocalDateTime ahora = LocalDateTime.now();
        String respuesta = observacion.trim();
        seleccionadas.forEach(s -> {
            s.setEstadoSolicitud(estado);
            s.setRespuesta(respuesta);
            s.setFechaRespuesta(ahora);
            s.setUsuarioAutorizador(autorizador);
        });
        solicitudCalificacionRepository.saveAll(seleccionadas);

        Map<Long, List<SolicitudCalificacion>> porEvaluacion = seleccionadas.stream()
                .collect(Collectors.groupingBy(s -> s.getCalificacion().getEvaluacion().getIdEvaluacion(), LinkedHashMap::new, Collectors.toList()));
        String decision = aprobada ? "Aprobada por 48 horas" : "Rechazada";
        porEvaluacion.values().forEach(grupo -> {
            SolicitudCalificacion primera = grupo.get(0);
            Evaluacion ev = primera.getCalificacion().getEvaluacion();
            String carnets = grupo.stream().map(s -> s.getCalificacion().getInscripcion().getMatricula().getEstudiante().getCarnet()).collect(Collectors.joining(", "));
            auditoriaService.registrarEvento("SOLICITUDES_CALIFICACION_" + nombreEstado, "solicitudes_calificacion",
                    primera.getIdSolicitud(), "Carnets afectados: " + carnets + "; decisión: " + decision + "; observación: " + respuesta);
            Docente docente = ev.getGrupo().getDocente();
            String correo = docente.getUsuario() == null ? null : docente.getUsuario().getCorreoInstitucional();
            if (correo != null && !correo.isBlank()) {
                List<EmailService.EstudianteResolucion> estudiantes = grupo.stream().map(s -> {
                    var e = s.getCalificacion().getInscripcion().getMatricula().getEstudiante();
                    return new EmailService.EstudianteResolucion(e.getCarnet(), e.getPersona().getNombres() + " " + e.getPersona().getApellidos());
                }).toList();
                emailService.enviarResolucionSolicitudesCalificacion(correo,
                        docente.getPersona().getNombres() + " " + docente.getPersona().getApellidos(),
                        ev.getGrupo().getMateria().getNombreMateria(), ev.getGrupo().getCodigoGrupo(),
                        ev.getGrupo().getCiclo().getCodigoCiclo(),
                        ev.getTipoEvaluacion().getTipoEvaluacion() + " " + ev.getNumeroEvaluacion(),
                        aprobada, respuesta, estudiantes);
            }
        });
    }

    public record DetalleSolicitudDTO(Long idSolicitud, Long idInscripcion, String carnet, String nombreCompleto,
                                       BigDecimal notaActual, String estado, String respuestaAdmin, LocalDateTime fechaRespuesta) {}
    public record SolicitudGrupoDTO(Long idEvaluacion, String nombreDocente, String correoDocente, String codigoMateria,
                                    String nombreMateria, String codigoGrupo, Long idCiclo, String codigoCiclo,
                                    String tipoEvaluacion, Integer numeroEvaluacion, LocalDateTime fechaCierreOriginal,
                                    LocalDateTime fechaSolicitud, String motivoDocente, List<DetalleSolicitudDTO> estudiantes) {}

    private boolean solicitudAprobadaVigente(Calificacion calificacion, LocalDateTime ahora) {
        return solicitudCalificacionRepository
                .findByCalificacion_IdCalificacionAndEstadoSolicitud_EstadoSolicitudIgnoreCaseOrderByFechaRespuestaDesc(
                        calificacion.getIdCalificacion(), "APROBADA")
                .stream()
                .anyMatch(s -> s.getFechaRespuesta() != null
                        && s.getFechaRespuesta().plusHours(48).isAfter(ahora)
                        && !("PUBLICADA".equalsIgnoreCase(calificacion.getEstadoCalificacion().getEstadoCalificacion())
                        && calificacion.getFechaPublicacion() != null
                        && !calificacion.getFechaPublicacion().isBefore(s.getFechaRespuesta())));
    }
}
