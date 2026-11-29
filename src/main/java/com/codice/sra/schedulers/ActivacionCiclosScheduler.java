package com.codice.sra.schedulers;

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
        scheduler.scheduleWithFixedDelay(this::revisarRecordatorios, Duration.ofMinutes(1));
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
