package com.codice.sra.services;

import com.codice.sra.dtos.AuditoriaItemDTO;
import com.codice.sra.dtos.AuditoriaResumenFiltrosDTO;
import com.codice.sra.models.Auditoria;
import com.codice.sra.models.Usuario;
import com.codice.sra.repositories.AuditoriaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class ConsultaAuditoriaService {
    private static final ZoneId ZONA = ZoneId.of("America/El_Salvador");
    private final AuditoriaRepository repository;

    public ConsultaAuditoriaService(AuditoriaRepository repository) { this.repository = repository; }

    public Page<AuditoriaItemDTO> buscar(int page, int size, String q, String tabla, String accion,
                                         Long idUsuario, Boolean soloSistema, LocalDate fechaDesde,
                                         LocalDate fechaHasta) {
        if (page < 0) throw new IllegalArgumentException("page debe ser mayor o igual a cero.");
        int pageSize = Math.max(1, Math.min(size, 100));
        Specification<Auditoria> specification = filtros(q, tabla, accion, idUsuario, soloSistema, fechaDesde, fechaHasta);
        PageRequest pageable = PageRequest.of(page, pageSize,
                Sort.by(Sort.Order.desc("fechaHora"), Sort.Order.desc("idAuditoria")));
        return repository.findAll(specification, pageable).map(this::toDto);
    }

    public AuditoriaResumenFiltrosDTO resumenFiltros() {
        LocalDate hoy = LocalDate.now(ZONA);
        Specification<Auditoria> delDia = (root, query, cb) -> cb.and(
                cb.greaterThanOrEqualTo(root.get("fechaHora"), inicio(hoy)),
                cb.lessThan(root.get("fechaHora"), inicio(hoy.plusDays(1))));
        long usuariosCount = repository.count((root, query, cb) -> cb.isNotNull(root.get("usuario")));
        long total = repository.count();
        Map<Long, AuditoriaResumenFiltrosDTO.Usuario> usuarios = new LinkedHashMap<>();
        repository.findAll((root, query, cb) -> cb.isNotNull(root.get("usuario"))).forEach(a -> {
            Usuario u = a.getUsuario();
            if (u != null) usuarios.putIfAbsent(u.getIdUsuario(), new AuditoriaResumenFiltrosDTO.Usuario(
                    u.getIdUsuario(), u.getPersona().getNombres() + " " + u.getPersona().getApellidos(), u.getCorreoInstitucional()));
        });
        return new AuditoriaResumenFiltrosDTO(repository.count(delDia), usuariosCount, total - usuariosCount,
                repository.findDistinctTablas(), repository.findDistinctAcciones(), usuarios.values().stream().toList());
    }

    private Specification<Auditoria> filtros(String q, String tabla, String accion, Long idUsuario,
                                              Boolean soloSistema, LocalDate fechaDesde, LocalDate fechaHasta) {
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                var usuario = root.join("usuario", jakarta.persistence.criteria.JoinType.LEFT);
                var persona = usuario.join("persona", jakarta.persistence.criteria.JoinType.LEFT);
                var nombre = cb.lower(cb.concat(cb.concat(persona.get("nombres"), " "), persona.get("apellidos")));
                var idTexto = cb.lower(cb.function("str", String.class, root.get("idRegistro")));
                predicates.add(cb.or(cb.like(cb.lower(root.get("descripcion")), pattern),
                        cb.like(cb.lower(root.get("direccionIp")), pattern), cb.like(idTexto, pattern),
                        cb.like(nombre, pattern), cb.like(cb.lower(usuario.get("correoInstitucional")), pattern)));
                query.distinct(true);
            }
            if (tabla != null && !tabla.isBlank()) predicates.add(cb.equal(cb.lower(root.get("tabla")), tabla.trim().toLowerCase(Locale.ROOT)));
            if (accion != null && !accion.isBlank()) predicates.add(cb.equal(cb.lower(root.get("accion")), accion.trim().toLowerCase(Locale.ROOT)));
            if (idUsuario != null) predicates.add(cb.equal(root.get("usuario").get("idUsuario"), idUsuario));
            if (Boolean.TRUE.equals(soloSistema)) predicates.add(cb.isNull(root.get("usuario")));
            if (fechaDesde != null) predicates.add(cb.greaterThanOrEqualTo(root.get("fechaHora"), inicio(fechaDesde)));
            if (fechaHasta != null) predicates.add(cb.lessThan(root.get("fechaHora"), inicio(fechaHasta.plusDays(1))));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    private OffsetDateTime inicio(LocalDate fecha) { return fecha.atStartOfDay(ZONA).toOffsetDateTime(); }

    private AuditoriaItemDTO toDto(Auditoria a) {
        Usuario u = a.getUsuario();
        return new AuditoriaItemDTO(a.getIdAuditoria(), u == null ? null : u.getIdUsuario(),
                u == null ? "Sistema / Automático" : u.getPersona().getNombres() + " " + u.getPersona().getApellidos(),
                u == null ? null : u.getCorreoInstitucional(), a.getAccion(), a.getTabla(), a.getIdRegistro(),
                a.getFechaHora(), a.getDireccionIp(), a.getDescripcion());
    }
}
