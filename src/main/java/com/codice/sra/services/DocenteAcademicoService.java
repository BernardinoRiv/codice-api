package com.codice.sra.services;

import com.codice.sra.dtos.*;
import com.codice.sra.models.*;
import com.codice.sra.repositories.*;
import com.codice.sra.utils.SecurityUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class DocenteAcademicoService {
    private static final ZoneId ZONE = ZoneId.of("America/El_Salvador");
    private final SecurityUtils security;
    private final DocenteRepository docentes;
    private final CicloRepository ciclos;
    private final GrupoRepository grupos;
    private final InscripcionRepository inscripciones;
    private final EvaluacionRepository evaluaciones;
    private final CalificacionRepository calificaciones;
    private final AsistenciaRepository asistencias;
    private final HorarioRepository horarios;
    private final PeriodoEvaluacionRepository periodos;
    private final PeriodoTipoEvaluacionRepository tiposPeriodo;
    private final EstudianteCarreraRepository carreras;

    public DocenteAcademicoService(SecurityUtils security, DocenteRepository docentes, CicloRepository ciclos,
            GrupoRepository grupos, InscripcionRepository inscripciones, EvaluacionRepository evaluaciones,
            CalificacionRepository calificaciones, AsistenciaRepository asistencias, HorarioRepository horarios,
            PeriodoEvaluacionRepository periodos, PeriodoTipoEvaluacionRepository tiposPeriodo,
            EstudianteCarreraRepository carreras) {
        this.security=security; this.docentes=docentes; this.ciclos=ciclos; this.grupos=grupos;
        this.inscripciones=inscripciones; this.evaluaciones=evaluaciones; this.calificaciones=calificaciones;
        this.asistencias=asistencias; this.horarios=horarios; this.periodos=periodos; this.tiposPeriodo=tiposPeriodo; this.carreras=carreras;
    }

    private Docente docente() { return docentes.findByUsuarioIdUsuario(security.obtenerIdUsuarioAutenticado()).orElseThrow(() -> new AccessDeniedException("Usuario no asociado a un docente")); }
    private Ciclo cicloActivo() { return ciclos.findAll().stream().filter(c -> c.getEstadoCiclo().getIdEstadoCiclo()==2).findFirst().orElse(null); }
    private List<Grupo> grupos(Docente d, Ciclo c) { return c == null ? List.of() : grupos.findByDocenteIdDocenteAndCicloIdCiclo(d.getIdDocente(),c.getIdCiclo()); }
    private boolean retirada(Inscripcion i) { String s=i.getEstadoInscripcion().getEstadoInscripcion(); return s != null && s.toUpperCase(Locale.ROOT).startsWith("RETIR"); }
    private List<Inscripcion> activas(Grupo g) { return inscripciones.findByGrupoIdGrupo(g.getIdGrupo()).stream().filter(i -> !retirada(i)).toList(); }
    private List<Calificacion> notas(Inscripcion i) { return calificaciones.findByInscripcionIdInscripcion(i.getIdInscripcion()).stream().filter(c -> c.getNota()!=null).toList(); }
    private BigDecimal promedio(Inscripcion i) {
        List<Calificacion> ns=notas(i); if(ns.isEmpty()) return null;
        BigDecimal sum=BigDecimal.ZERO, peso=BigDecimal.ZERO;
        for(Calificacion c:ns) {
            BigDecimal p=BigDecimal.ONE;
            PeriodoEvaluacion pe=c.getEvaluacion().getPeriodoEvaluacion();
            if(pe!=null) for(PeriodoTipoEvaluacion pt:tiposPeriodo.findByPeriodoEvaluacionIdPeriodoEvaluacion(pe.getIdPeriodoEvaluacion()))
                if(Objects.equals(pt.getTipoEvaluacion().getIdTipoEvaluacion(),c.getEvaluacion().getTipoEvaluacion().getIdTipoEvaluacion())) p=pt.getPorcentaje();
            sum=sum.add(c.getNota().multiply(p)); peso=peso.add(p);
        }
        return peso.signum()==0?null:sum.divide(peso,2,RoundingMode.HALF_UP);
    }
    private List<Asistencia> registros(Inscripcion i) { return asistencias.findByGrupoAndEstudiante(i.getGrupo().getIdGrupo(),i.getMatricula().getEstudiante().getIdEstudiante()).stream().filter(a -> Objects.equals(a.getInscripcion().getIdInscripcion(),i.getIdInscripcion())).toList(); }
    private record ResumenAsistencia(int asistidas, int tardanzas, int justificadas, int inasistencias) {
        int totalSesiones() { return asistidas + tardanzas + justificadas + inasistencias; }
        BigDecimal porcentaje() {
            int total = totalSesiones();
            if (total == 0) return BigDecimal.valueOf(100.0);
            return BigDecimal.valueOf(((total - inasistencias) * 100.0) / total).setScale(1, RoundingMode.HALF_UP);
        }
    }
    private ResumenAsistencia resumenAsistencia(List<Asistencia> registros) {
        int asistidas=0, tardanzas=0, justificadas=0, inasistencias=0;
        for (Asistencia a : registros) {
            String est = a.getEstadoAsistencia().getEstadoAsistencia().trim().toUpperCase(java.util.Locale.ROOT);
            if (est.contains("AUSEN") || est.contains("INASIST") || est.contains("FALTA")) inasistencias++;
            else if (est.contains("TARD")) tardanzas++;
            else if (est.contains("JUSTIF")) justificadas++;
            else asistidas++;
        }
        return new ResumenAsistencia(asistidas,tardanzas,justificadas,inasistencias);
    }
    private String nombre(Estudiante e) { return e.getPersona().getNombres()+" "+e.getPersona().getApellidos(); }
    private String correo(Estudiante e) { return e.getUsuario()==null?"Pendiente":e.getUsuario().getCorreoInstitucional(); }
    private String carrera(Estudiante e) { return carreras.findNombreCarreraByEstudianteId(e.getIdEstudiante()).orElse("Pendiente"); }
    private int countActivas(Grupo g) { return activas(g).size(); }

    public DocenteDashboardDTO dashboard() {
        Docente d=docente(); Ciclo ciclo=cicloActivo(); List<Grupo> gs=grupos(d,ciclo); LocalDateTime ahora=LocalDateTime.now(ZONE);
        LocalTime hora=ahora.toLocalTime(); String dia=ahora.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL,new Locale("es","ES"));
        List<DocenteDashboardDTO.ClaseHoy> clases=new ArrayList<>(); List<DocenteDashboardDTO.AlertaEstudiante> alertas=new ArrayList<>();
        List<DocenteDashboardDTO.ResumenGrupo> resumen=new ArrayList<>(); int total=0, riesgoNota=0, riesgoAsis=0, evalActivas=0;
        for(Grupo g:gs) {
            List<Inscripcion> ins=activas(g); total+=ins.size();
            for(Evaluacion ev:evaluaciones.findByGrupoIdGrupo(g.getIdGrupo())) if(!ahora.isBefore(ev.getFechaInicio())&&!ahora.isAfter(ev.getFechaFin())) evalActivas++;
            List<DocenteDashboardDTO.HorarioResumen> hrs=new ArrayList<>();
            for(Horario h:horarios.findByGrupoIdGrupo(g.getIdGrupo())) {
                String aula=h.getAula()==null?"Virtual":h.getAula().getCodigoAula();
                hrs.add(new DocenteDashboardDTO.HorarioResumen(h.getDia().getDia(),h.getHoraInicio(),h.getHoraFin(),aula));
                if(h.getDia().getDia().equalsIgnoreCase(dia)) clases.add(new DocenteDashboardDTO.ClaseHoy(g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),h.getHoraInicio(),h.getHoraFin(),aula,ins.size(),!hora.isBefore(h.getHoraInicio().minusMinutes(15))&&!hora.isAfter(h.getHoraFin())));
            }
            BigDecimal suma=BigDecimal.ZERO; int conNota=0, sesiones=0, faltasGrupo=0, riesgo=0;
            for(Inscripcion i:ins) {
                BigDecimal p=promedio(i); List<Asistencia> a=registros(i); ResumenAsistencia asistencia=resumenAsistencia(a); BigDecimal pct=asistencia.porcentaje(); int falt=asistencia.inasistencias(); sesiones+=asistencia.totalSesiones(); faltasGrupo+=falt;
                boolean rn=p!=null&&p.compareTo(BigDecimal.valueOf(6))<0, ra=asistencia.totalSesiones()>0&&pct.compareTo(BigDecimal.valueOf(80))<0;
                if(p!=null){suma=suma.add(p);conNota++;} if(rn)riesgoNota++; if(ra)riesgoAsis++;
                if(rn||(asistencia.totalSesiones()>0&&pct.compareTo(BigDecimal.valueOf(85))<0)) {
                    List<String> motivos=new ArrayList<>(); if(rn)motivos.add("PROMEDIO_BAJO"); if(ra)motivos.add("ASISTENCIA_BAJA"); else if(asistencia.totalSesiones()>0&&pct.compareTo(BigDecimal.valueOf(85))<0)motivos.add("ASISTENCIA_PREVENTIVA");
                    alertas.add(new DocenteDashboardDTO.AlertaEstudiante(i.getIdInscripcion(),i.getMatricula().getEstudiante().getIdEstudiante(),i.getMatricula().getEstudiante().getCarnet(),nombre(i.getMatricula().getEstudiante()),g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),p,pct,falt,asistencia.totalSesiones(),rn||ra?"ALTO":"MEDIO",motivos)); riesgo++;
                }
            }
            BigDecimal prom=conNota==0?BigDecimal.ZERO.setScale(2):suma.divide(BigDecimal.valueOf(conNota),2,RoundingMode.HALF_UP);
        BigDecimal pctGrupo=sesiones==0?BigDecimal.valueOf(100.0):BigDecimal.valueOf(((sesiones-faltasGrupo)*100.0)/sesiones).setScale(1,RoundingMode.HALF_UP);
            resumen.add(new DocenteDashboardDTO.ResumenGrupo(g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),ins.size(),prom,pctGrupo,riesgo,hrs));
        }
        clases.sort(Comparator.comparing(DocenteDashboardDTO.ClaseHoy::horaInicio));
        alertas.sort(Comparator.comparing(DocenteDashboardDTO.AlertaEstudiante::nivelRiesgo).thenComparing(a->a.porcentajeAsistencia()).thenComparing(a->a.promedioActual(),Comparator.nullsLast(Comparator.naturalOrder())));
        return new DocenteDashboardDTO(new DocenteDashboardDTO.Kpis(clases.size(),evalActivas,total,riesgoNota,riesgoAsis),clases,alertas,resumen);
    }

    public DirectorioEstudiantesDocenteDTO directorio(Long idGrupo) {
        Docente d=docente(); List<Grupo> gs=grupos(d,cicloActivo());
        if(idGrupo!=null && gs.stream().noneMatch(g->g.getIdGrupo().equals(idGrupo))) throw new AccessDeniedException("El grupo no pertenece al docente autenticado");
        List<DirectorioEstudiantesDocenteDTO.Grupo> gDTO=gs.stream().map(g->new DirectorioEstudiantesDocenteDTO.Grupo(g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),countActivas(g))).toList();
        return new DirectorioEstudiantesDocenteDTO(gDTO,gs.stream().filter(g->idGrupo==null||g.getIdGrupo().equals(idGrupo)).flatMap(g->activas(g).stream().map(i->{Estudiante e=i.getMatricula().getEstudiante(); BigDecimal p=promedio(i); List<Asistencia>a=registros(i); ResumenAsistencia ra=resumenAsistencia(a); BigDecimal pct=ra.porcentaje(); String estado=p!=null&&p.compareTo(BigDecimal.valueOf(6))<0||pct.compareTo(BigDecimal.valueOf(80))<0?"EN_RIESGO":p!=null&&p.compareTo(BigDecimal.valueOf(6.5))<0||pct.compareTo(BigDecimal.valueOf(85))<0?"PREVENTIVO":"OPTIMO"; return new DirectorioEstudiantesDocenteDTO.Estudiante(i.getIdInscripcion(),e.getIdEstudiante(),e.getCarnet(),e.getPersona().getNombres(),e.getPersona().getApellidos(),nombre(e),correo(e),carrera(e),g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),p,pct,ra.inasistencias(),ra.totalSesiones(),estado);})).sorted(Comparator.comparing(DirectorioEstudiantesDocenteDTO.Estudiante::apellidos).thenComparing(DirectorioEstudiantesDocenteDTO.Estudiante::nombres)).toList());
    }

    public FichaEstudianteDocenteDTO ficha(Long id) {
        Inscripcion i=inscripciones.findById(id).orElseThrow(()->new NoSuchElementException("Inscripción no encontrada"));
        if(!Objects.equals(i.getGrupo().getDocente().getIdDocente(),docente().getIdDocente())) throw new AccessDeniedException("La inscripción no pertenece al docente autenticado");
        Estudiante e=i.getMatricula().getEstudiante(); Grupo g=i.getGrupo(); List<Calificacion> ns=notas(i); List<Asistencia> as=registros(i); ResumenAsistencia resumenAsistencia=resumenAsistencia(as); BigDecimal avg=promedio(i), pct=resumenAsistencia.porcentaje();
        Map<Integer,List<Calificacion>> porPeriodo=ns.stream().filter(c->c.getEvaluacion().getPeriodoEvaluacion()!=null).collect(Collectors.groupingBy(c->c.getEvaluacion().getPeriodoEvaluacion().getPeriodo()));
        List<FichaEstudianteDocenteDTO.Periodo> ps=new ArrayList<>(); Map<Integer,BigDecimal> medias=new TreeMap<>();
        for(int n=1;n<=3;n++) {
            final int periodoActual=n;
            PeriodoEvaluacion pe=periodos.findByCicloIdCiclo(g.getCiclo().getIdCiclo()).stream().filter(x->x.getPeriodo()==periodoActual).findFirst().orElse(null);
            BigDecimal peso=pe==null?BigDecimal.valueOf(n==3?40:30):pe.getPorcentaje(); BigDecimal lab=null,par=null;
            for(Calificacion c:porPeriodo.getOrDefault(n,List.of())) { String tipo=c.getEvaluacion().getTipoEvaluacion().getTipoEvaluacion().toUpperCase(Locale.ROOT); if(tipo.contains("LAB"))lab=lab==null?c.getNota():lab.add(c.getNota()); else if(tipo.contains("PARC"))par=par==null?c.getNota():par.add(c.getNota()); }
            if(lab!=null)lab=lab.divide(BigDecimal.valueOf(porPeriodo.get(n).stream().filter(c->c.getEvaluacion().getTipoEvaluacion().getTipoEvaluacion().toUpperCase(Locale.ROOT).contains("LAB")).count()),2,RoundingMode.HALF_UP);
            if(par!=null)par=par.divide(BigDecimal.valueOf(porPeriodo.get(n).stream().filter(c->c.getEvaluacion().getTipoEvaluacion().getTipoEvaluacion().toUpperCase(Locale.ROOT).contains("PARC")).count()),2,RoundingMode.HALF_UP);
            BigDecimal pesoLab=BigDecimal.ONE, pesoPar=BigDecimal.ONE;
            if(pe!=null) for(PeriodoTipoEvaluacion pt:tiposPeriodo.findByPeriodoEvaluacionIdPeriodoEvaluacion(pe.getIdPeriodoEvaluacion())) {
                String tipo=pt.getTipoEvaluacion().getTipoEvaluacion().toUpperCase(Locale.ROOT);
                if(tipo.contains("LAB")) pesoLab=pt.getPorcentaje(); else if(tipo.contains("PARC")) pesoPar=pt.getPorcentaje();
            }
            BigDecimal sumaP=BigDecimal.ZERO, pesoP=BigDecimal.ZERO;
            if(lab!=null){sumaP=sumaP.add(lab.multiply(pesoLab));pesoP=pesoP.add(pesoLab);}
            if(par!=null){sumaP=sumaP.add(par.multiply(pesoPar));pesoP=pesoP.add(pesoPar);}
            BigDecimal m=pesoP.signum()==0?null:sumaP.divide(pesoP,2,RoundingMode.HALF_UP); if(m!=null)medias.put(n,m);
            ps.add(new FichaEstudianteDocenteDTO.Periodo(n,peso,lab,par,m,lab==null&&par==null?"PENDIENTE":lab!=null&&par!=null?"COMPLETO":"PARCIAL"));
        }
        List<BigDecimal> vals=new ArrayList<>(medias.values()); String tendencia="SIN_DATOS"; if(vals.size()>=2){int z=vals.size();BigDecimal dif=vals.get(z-1).subtract(vals.get(z-2)); tendencia=dif.compareTo(new BigDecimal("0.20"))>=0?"MEJORANDO":dif.compareTo(new BigDecimal("-0.20"))<=0?"BAJANDO":"ESTABLE";}
        List<FichaEstudianteDocenteDTO.Asistencia> hist=as.stream().sorted(Comparator.comparing((Asistencia a)->a.getClase().getFechaClase()).reversed()).map(a->new FichaEstudianteDocenteDTO.Asistencia(a.getClase().getFechaClase(),a.getEstadoAsistencia().getEstadoAsistencia(),null)).toList();
        String estadoAs=pct.compareTo(BigDecimal.valueOf(80))<0?"EN_RIESGO":pct.compareTo(BigDecimal.valueOf(85))<0?"PREVENTIVO":"OPTIMO";
        return new FichaEstudianteDocenteDTO(new FichaEstudianteDocenteDTO.Estudiante(e.getIdEstudiante(),id,e.getCarnet(),nombre(e),correo(e),carrera(e),i.getEstadoInscripcion().getEstadoInscripcion()),new FichaEstudianteDocenteDTO.Grupo(g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),g.getCiclo().getCodigoCiclo()),new FichaEstudianteDocenteDTO.Resumen(avg, new BigDecimal("6.00"),pct,resumenAsistencia.totalSesiones(),resumenAsistencia.asistidas(),resumenAsistencia.tardanzas(),resumenAsistencia.justificadas(),resumenAsistencia.inasistencias(),estadoAs,tendencia),ps,hist);
    }

    public HistorialCiclosDocenteDTO historial() {
        Docente d=docente(); List<HistorialCiclosDocenteDTO.Ciclo> out=new ArrayList<>();
        ciclos.findAll().stream().filter(c->c.getEstadoCiclo().getIdEstadoCiclo()==3).sorted(Comparator.comparing(Ciclo::getAnio).thenComparing(Ciclo::getNumeroCiclo).reversed()).forEach(c->{List<Grupo> own=grupos.findByDocenteIdDocenteAndCicloIdCiclo(d.getIdDocente(),c.getIdCiclo()); if(own.isEmpty())return; List<HistorialCiclosDocenteDTO.Grupo> rows=new ArrayList<>(); for(Grupo g:own){List<Inscripcion> all=inscripciones.findByGrupoIdGrupo(g.getIdGrupo()); int ret=0,pass=0,fail=0,ct=0;BigDecimal sum=BigDecimal.ZERO; for(Inscripcion i:all){if(retirada(i)){ret++;continue;}BigDecimal p=promedio(i);if(p!=null){sum=sum.add(p);ct++;if(p.compareTo(BigDecimal.valueOf(6))>=0)pass++;else fail++;}} List<Asistencia> aa=asistencias.findByGrupoIdGrupo(g.getIdGrupo()); ResumenAsistencia ra=resumenAsistencia(aa); BigDecimal ap=ra.porcentaje(); rows.add(new HistorialCiclosDocenteDTO.Grupo(g.getIdGrupo(),g.getMateria().getCodigoMateria(),g.getMateria().getNombreMateria(),g.getCodigoGrupo(),all.size(),pass,fail,ret,ct==0?BigDecimal.ZERO.setScale(2):sum.divide(BigDecimal.valueOf(ct),2,RoundingMode.HALF_UP),ap));}out.add(new HistorialCiclosDocenteDTO.Ciclo(c.getIdCiclo(),c.getCodigoCiclo(),c.getAnio(),c.getNumeroCiclo(),rows));}); return new HistorialCiclosDocenteDTO(out);
    }
}
