package com.codice.sra.schedulers;

import com.codice.sra.exceptions.GrupoException;
import com.codice.sra.models.ProgramacionActivacionCiclo;
import com.codice.sra.repositories.ProgramacionActivacionCicloRepository;
import com.codice.sra.services.CicloService;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class ActivacionCiclosScheduler {

    private final ProgramacionActivacionCicloRepository programacionRepository;
    private final CicloService cicloService;

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    @EventListener(ApplicationReadyEvent.class)
    public void iniciar() {
        scheduler.setThreadNamePrefix("activacion-ciclos-");
        scheduler.initialize();
        scheduler.scheduleWithFixedDelay(this::revisarProgramaciones, Duration.ofMinutes(1));
    }

    private void revisarProgramaciones() {
        revisarActivaciones();
        revisarRecordatorios();
    }

    private void revisarActivaciones() {
        var pendientes = programacionRepository.buscarActivacionesPendientes(
                ProgramacionActivacionCiclo.Estado.PENDIENTE, OffsetDateTime.now());

        for (var pendiente : pendientes) {
            Long idCiclo = pendiente.getIdCiclo();
            OffsetDateTime fechaRegistro = pendiente.getFechaRegistro();

            try {
                cicloService.ejecutarActivacionProgramada(idCiclo, fechaRegistro);
            } catch (RuntimeException ex) {
                log.error("Falló la activación programada del ciclo ID {}", idCiclo, ex);
                String motivo = ex instanceof GrupoException
                        ? ex.getMessage()
                        : "Ocurrió un error interno durante el relevo. Consulta el registro de la API.";

                try {
                    cicloService.registrarFalloActivacionProgramada(idCiclo, fechaRegistro, motivo);
                } catch (RuntimeException errorRegistro) {
                    log.error("No se pudo registrar el fallo de activación del ciclo ID {}",
                            idCiclo, errorRegistro);
                }
            }
        }
    }

    private void revisarRecordatorios() {
        var ciclosPendientes = programacionRepository.buscarCiclosConRecordatorioPendiente(
                ProgramacionActivacionCiclo.Estado.PENDIENTE, OffsetDateTime.now());

        for (Long idCiclo : ciclosPendientes) {
            try {
                cicloService.enviarRecordatorioActivacionPendiente(idCiclo);
            } catch (RuntimeException ex) {
                log.warn("No se pudo enviar el recordatorio de activación para el ciclo ID {}",
                        idCiclo, ex);
            }
        }
    }

    @PreDestroy
    public void detener() {
        scheduler.shutdown();
    }
}
