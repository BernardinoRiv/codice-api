package com.codice.sra.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

@Entity
@Table(name = "programaciones_activacion_ciclo", schema = "public")
@Getter
@Setter
@NoArgsConstructor
public class ProgramacionActivacionCiclo {

    public enum Estado {
        PENDIENTE,
        EJECUTADA,
        CANCELADA,
        FALLIDA
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_programacion")
    private Long idProgramacion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_ciclo", nullable = false, unique = true)
    private Ciclo ciclo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_usuario_programador", nullable = false)
    private Usuario usuarioProgramador;

    @Column(name = "fecha_activacion", nullable = false)
    private OffsetDateTime fechaActivacion;

    @Column(name = "fecha_recordatorio", nullable = false)
    private OffsetDateTime fechaRecordatorio;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 20)
    private Estado estado = Estado.PENDIENTE;

    @Column(name = "fecha_registro", nullable = false)
    private OffsetDateTime fechaRegistro;

    @Column(name = "fecha_recordatorio_enviado")
    private OffsetDateTime fechaRecordatorioEnviado;

    @Column(name = "fecha_resolucion")
    private OffsetDateTime fechaResolucion;

    @Column(name = "ultimo_error", columnDefinition = "text")
    private String ultimoError;

    @PrePersist
    protected void registrarFechaCreacion() {
        if (fechaRegistro == null) {
            fechaRegistro = OffsetDateTime.now();
        }
    }
}
