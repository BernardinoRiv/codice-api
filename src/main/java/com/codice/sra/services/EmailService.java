package com.codice.sra.services;

import com.codice.sra.dtos.AlertaSeguridadDTO;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.core.io.ByteArrayResource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Slf4j
@Service
public class EmailService {

    private final JavaMailSender mailSender;

    public EmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    // ==========================================
    // PLANTILLA BASE (Reutilizada en diseño)
    // ==========================================
    private static final String CSS_BASE = """
        body { font-family: 'Helvetica Neue', Helvetica, Arial, sans-serif; background-color: #f4f5f7; margin: 0; padding: 20px 0; }
        .email-container { max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 8px; overflow: hidden; box-shadow: 0 4px 15px rgba(0,0,0,0.05); }
        .email-header { background-color: #111111; text-align: center; padding: 25px; border-bottom: 4px solid #b30000; }
        .email-header img { max-width: 120px; height: auto; }
        .email-body { padding: 35px 30px; color: #333333; line-height: 1.6; }
        .email-body h2 { color: #b30000; margin-top: 0; font-size: 22px; }
        .email-footer { background-color: #f9fafb; text-align: center; padding: 20px; font-size: 12px; color: #6b7280; border-top: 1px solid #e5e7eb; }
        .highlight-box { background-color: #fafafa; border: 1px solid #eeeeee; border-left: 4px solid #b30000; padding: 20px; margin: 25px 0; border-radius: 4px; }
    """;

    // 1. Correo de Credenciales Básicas
    public void enviarCredenciales(String destinatario, String nombreCompleto, String correoInstitucional, String passwordTemporal) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setTo(destinatario);
            helper.setSubject("Bienvenido al Sistema de Registro Académico (SRA) - UMA");

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>Acceso al Sistema SRA</h2>
                            <p>Estimado/a <strong>%s</strong>,</p>
                            <p>Su cuenta institucional dentro del Sistema de Registro Académico de la Universidad Modular Abierta ha sido configurada con éxito.</p>
                            
                            <div class="highlight-box">
                                <p style="margin: 0 0 10px 0;"><strong>Correo Institucional:</strong> <span style="color: #0056b3;">%s</span></p>
                                <p style="margin: 0;"><strong>Contraseña Temporal:</strong> <span style="font-family: monospace; font-size: 16px; font-weight: bold; color: #b30000;">%s</span></p>
                            </div>
                            
                            <p>Por motivos de seguridad, le solicitamos iniciar sesión en la plataforma y modificar su contraseña temporal a la brevedad posible.</p>
                            <p>Atentamente,<br><strong>Dirección de Tecnologías - UMA</strong></p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreCompleto, correoInstitucional, passwordTemporal);

            helper.setText(htmlContent, true);
            mailSender.send(mimeMessage);
        } catch (MessagingException e) {
            throw new RuntimeException("Error al enviar el correo electrónico con HTML", e);
        }
    }

    // 2. Correo Especial de Bienvenida y Credenciales (NUEVO INGRESO)
    @Async
    public void enviarCredencialesYBienvenida(String correoDestino, String nombreCompleto, String carnet, String correoInstitucional, String passwordTemporal) {
        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, true, "UTF-8");

            helper.setTo(correoDestino);
            helper.setSubject("¡Bienvenido/a a UMA! - Credenciales de Estudiante");

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>¡Bienvenido/a a la Universidad Modular Abierta!</h2>
                            <p>Hola <strong>%s</strong>,</p>
                            <p>Nos llena de alegría confirmarte que tu proceso de matrícula ha finalizado con éxito. A partir de hoy, eres oficialmente parte de nuestra comunidad estudiantil.</p>
                            
                            <div class="highlight-box">
                                <p style="margin: 0 0 12px 0; font-size: 15px;"><strong>Carnet Estudiantil:</strong> <span style="font-weight: bold; font-size: 16px; color: #111;">%s</span></p>
                                <p style="margin: 0 0 12px 0; font-size: 15px;"><strong>Correo Institucional:</strong> <span style="color: #0056b3;">%s</span></p>
                                <p style="margin: 0; font-size: 15px;"><strong>Contraseña Temporal:</strong> <span style="font-family: monospace; font-size: 18px; font-weight: bold; color: #b30000; background: #f0f0f0; padding: 2px 6px; border-radius: 4px;">%s</span></p>
                            </div>
                            
                            <p>Para garantizar la seguridad de tu información, te solicitamos iniciar sesión en el <strong>Portal Códice SRA</strong> y personalizar tu contraseña lo antes posible.</p>
                            <p>¡Te deseamos el mayor de los éxitos en tu carrera profesional!</p>
                            <p style="margin-top: 30px;">Saludos cordiales,<br><strong>Administración Académica - UMA</strong></p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreCompleto, carnet, correoInstitucional, passwordTemporal);

            helper.setText(htmlContent, true);
            mailSender.send(mensaje);
            log.info("Correo de bienvenida y credenciales enviado a: {}", correoDestino);
        } catch (MessagingException e) {
            log.error("Error al enviar correo de bienvenida a {}: {}", correoDestino, e.getMessage());
        }
    }

    // 3. Alerta de Seguridad
    public void enviarAlertaSeguridad(AlertaSeguridadDTO alerta) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setTo(alerta.getCorreoDestinatario());
            helper.setSubject("⚠️ Alerta de Seguridad: Nuevo inicio de sesión en SRA");

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header" style="background-color: #b30000; border-bottom: none;">
                            <h2 style="color: white; margin: 0;">⚠️ Alerta de Seguridad</h2>
                        </div>
                        <div class="email-body">
                            <p>Estimado/a <strong>%s</strong>,</p>
                            <p>Hemos detectado un inicio de sesión en su cuenta del Sistema de Registro Académico (SRA) desde un dispositivo o ubicación que no reconocemos.</p>
                            
                            <div class="highlight-box" style="border-left-color: #ffc107; background-color: #fffdf5;">
                                <div style="display: flex; justify-content: space-between; padding: 8px 0; border-bottom: 1px solid #eee;">
                                    <strong>Fecha y Hora:</strong> <span>%s</span>
                                </div>
                                <div style="display: flex; justify-content: space-between; padding: 8px 0; border-bottom: 1px solid #eee;">
                                    <strong>Dirección IP:</strong> <span style="font-family: monospace;">%s</span>
                                </div>
                                <div style="display: flex; justify-content: space-between; padding: 8px 0;">
                                    <strong>Dispositivo:</strong> <span>%s</span>
                                </div>
                            </div>
                            
                            <p><strong>¿Fue usted?</strong><br>Si usted realizó este inicio de sesión, puede ignorar este correo.</p>
                            <p><strong>¿No fue usted?</strong><br>Le recomendamos cambiar su contraseña inmediatamente.</p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, alerta.getNombreDestinatario(), alerta.getFechaEvento().toString().replace('T', ' '), alerta.getDireccionIpSospechosa(), alerta.getDispositivoSospechoso());

            helper.setText(htmlContent, true);
            mailSender.send(mimeMessage);
        } catch (MessagingException e) {
            throw new RuntimeException("Error al enviar la alerta de seguridad", e);
        }
    }

    // 4. Comprobante de Pago Electrónico
    public void enviarComprobantePago(String destinatario, String nombreEstudiante, String numeroFactura, byte[] pdfBytes) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setTo(destinatario);
            helper.setSubject("Comprobante de Pago Electrónico SRA - " + numeroFactura);

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>Pago Procesado Exitosamente</h2>
                            <p>Estimado/a <strong>%s</strong>,</p>
                            <p>Le confirmamos que hemos recibido y procesado su pago en la ventanilla financiera de la universidad.</p>
                            
                            <div class="highlight-box" style="border-left-color: #111111;">
                                <p>Adjunto a este correo encontrará su comprobante electrónico en formato PDF (Factura: <strong>%s</strong>).</p>
                                <p style="margin-bottom: 0;">Puede guardarlo para sus registros personales o cualquier trámite académico futuro.</p>
                            </div>
                            
                            <p>Atentamente,<br><strong>Departamento de Finanzas - UMA</strong></p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreEstudiante, numeroFactura);

            helper.setText(htmlContent, true);
            ByteArrayResource pdfAdjunto = new ByteArrayResource(pdfBytes);
            helper.addAttachment("Factura_UMA_" + numeroFactura + ".pdf", pdfAdjunto);
            mailSender.send(mimeMessage);
        } catch (MessagingException e) {
            throw new RuntimeException("Error al enviar el comprobante de pago", e);
        }
    }

    public void enviarCredencialesYComprobanteBeca(String destinatario, String nombre, String carnet,
                                                    String correoInstitucional, String claveTemporal,
                                                    String numeroFactura, byte[] pdf) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(destinatario);
            helper.setSubject("Adjudicación de beca 100% y credenciales UMA");
            String html = String.format("""
                    <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container"><div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                    <div class="email-body"><h2>Adjudicación de beca institucional 100%%</h2>
                    <p>Hola <strong>%s</strong>, tu beca institucional del 100%% fue adjudicada. Se adjunta tu comprobante oficial <strong>%s</strong>.</p>
                    <div class="highlight-box"><p><strong>Carnet:</strong> %s</p><p><strong>Correo institucional:</strong> %s</p>
                    <p><strong>Contraseña temporal:</strong> %s</p></div>
                    <p>Por seguridad, cambia tu contraseña al ingresar al sistema.</p></div>
                    <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div></div></body></html>
                    """, CSS_BASE, nombre, numeroFactura, carnet, correoInstitucional, claveTemporal);
            helper.setText(html, true);
            helper.addAttachment("Comprobante_Adjudicacion_Beca_100.pdf", new ByteArrayResource(pdf));
            mailSender.send(message);
            log.info("Comprobante de beca 100% {} enviado a {}", numeroFactura, destinatario);
        } catch (MessagingException e) {
            log.error("No se pudo enviar comprobante de beca 100% {} a {}: {}", numeroFactura, destinatario, e.getMessage(), e);
            throw new RuntimeException("Error al enviar credenciales y comprobante de beca.", e);
        }
    }

    // 5. Código de Recuperación
    public void enviarCodigoRecuperacion(String correoDestino, String nombreUsuario, String codigoCrudo) {
        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, true, "UTF-8");

            helper.setTo(correoDestino);
            helper.setSubject("Código de Recuperación de Contraseña - SRA UMA");

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>Recuperación de Acceso</h2>
                            <p>Hola <strong>%s</strong>,</p>
                            <p>Hemos recibido una solicitud para restablecer la contraseña de tu cuenta. Ingresa el siguiente código de seguridad:</p>
                            
                            <div style="background-color: #f4f4f7; padding: 25px; text-align: center; border-radius: 8px; margin: 30px 0; border: 1px dashed #cccccc;">
                                <span style="font-size: 38px; font-weight: 900; letter-spacing: 8px; color: #b30000; font-family: monospace;">%s</span>
                            </div>
                            
                            <p style="color: #666; font-size: 13px;">Este código es válido únicamente por <strong>15 minutos</strong>.</p>
                            <p style="color: #666; font-size: 13px;">Si no solicitaste este cambio, por favor ignora este correo.</p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreUsuario, codigoCrudo);

            helper.setText(htmlContent, true);
            mailSender.send(mensaje);
        } catch (Exception e) {
            throw new RuntimeException("Error al enviar el código de recuperación", e);
        }
    }

    // 6. Recordatorio de Pago
    @Async
    public void enviarRecordatorioPago(String correoDestino, String nombreEstudiante, String concepto, String fechaLimite, String monto) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(correoDestino);
            helper.setSubject("Códice SRA - Recordatorio de Vencimiento de Cuota");

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>Recordatorio de Pago</h2>
                            <p>Hola <strong>%s</strong>,</p>
                            <p>Te recordamos que tu arancel correspondiente a <strong>%s</strong> está próximo a vencer.</p>
                            
                            <div class="highlight-box">
                                <p style="margin: 0 0 10px 0; font-size: 16px;"><strong>Monto a cancelar:</strong> <span style="color: #b30000; font-weight: bold;">$%s</span></p>
                                <p style="margin: 0;"><strong>Fecha límite sin mora:</strong> %s</p>
                            </div>
                            
                            <p style="font-size: 13px; color: #666;">Para evitar recargos por mora ($5.00), te invitamos a realizar tu pago en la ventanilla financiera antes de la fecha indicada.</p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreEstudiante, concepto, monto, fechaLimite);

            helper.setText(htmlContent, true);
            mailSender.send(message);
            log.info("Recordatorio de pago enviado a {}", correoDestino);
        } catch (Exception e) {
            log.error("Error al enviar recordatorio de pago a {}: {}", correoDestino, e.getMessage());
        }
    }

    // 7. Notificación de Nota
    @Async
    public void enviarNotificacionNota(String correoDestino, String nombreEstudiante, String materia, String evaluacion, String nota) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(correoDestino);
            helper.setSubject("Códice SRA - Nueva Calificación Publicada");

            double notaValor = 0.0;
            try { notaValor = Double.parseDouble(nota); } catch (Exception e) {}

            String colorNota = notaValor >= 6.0 ? "#15803d" : "#b30000";
            String feedback = notaValor >= 6.0 ? "¡Sigue así con tu buen rendimiento!" : "Te animamos a esforzarte más en las próximas evaluaciones.";

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>Calificación Publicada</h2>
                            <p>Hola <strong>%s</strong>,</p>
                            <p>Tu catedrático ha publicado oficialmente una nueva nota en el sistema para la materia de <strong>%s</strong>.</p>
                            
                            <div style="text-align: center; margin: 35px 0;">
                                <p style="font-size: 13px; color: #666; text-transform: uppercase; font-weight: bold; margin-bottom: 10px;">%s</p>
                                <span style="font-size: 45px; font-weight: 900; color: %s; border: 3px solid %s; padding: 15px 40px; border-radius: 12px; display: inline-block;">%s</span>
                            </div>
                            
                            <p style="text-align: center; font-style: italic; color: #555;">%s</p>
                            <p style="font-size: 13px; color: #888; text-align: center; margin-top: 30px; border-top: 1px solid #eee; padding-top: 15px;">Ingresa a tu portal estudiantil para ver el detalle de tu rendimiento.</p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreEstudiante, materia, evaluacion, colorNota, colorNota, nota, feedback);

            helper.setText(htmlContent, true);
            mailSender.send(message);
            log.info("Notificación de nota enviada a {}", correoDestino);
        } catch (Exception e) {
            log.error("Error al enviar notificación de nota a {}: {}", correoDestino, e.getMessage());
        }
    }

    public void enviarRecordatorioActivacionCiclo(
            String destinatario, String codigoCiclo, OffsetDateTime fechaActivacion) {
        String contenido = """
                <p>La activación automática del ciclo <strong>%s</strong> sigue pendiente.</p>
                <div class="highlight-box">
                    <p><strong>Fecha y hora programadas:</strong> %s (El Salvador).</p>
                </div>
                <p>Puedes revisar o cancelar la programación en Gestión de ciclos.</p>
                """.formatted(HtmlUtils.htmlEscape(codigoCiclo), formatearFechaCiclo(fechaActivacion));

        enviarCorreoAdministradorCiclos(
                destinatario, "Códice SRA - Próxima activación del ciclo " + codigoCiclo,
                "Próxima activación de ciclo", contenido, null, null);
    }

    public void enviarResultadoActivacionCiclo(
            String destinatario, String codigoCiclo, OffsetDateTime fechaIntento,
            boolean activado, String detalle) {
        enviarResultadoActivacionCiclo(destinatario, codigoCiclo, fechaIntento, activado, detalle, null);
    }

    public void enviarResultadoActivacionCiclo(
            String destinatario, String codigoCiclo, OffsetDateTime fechaIntento,
            boolean activado, String detalle, byte[] informeAranceles) {
        String titulo = activado ? "Ciclo activado" : "No se pudo activar el ciclo";
        byte[] adjunto = activado ? informeAranceles : null;
        String contenido = """
                <div class="highlight-box">
                    <p><strong>Ciclo:</strong> %s</p>
                    <p><strong>Fecha y hora:</strong> %s (El Salvador).</p>
                    <p>%s</p>
                </div>
                %s
                """.formatted(
                HtmlUtils.htmlEscape(codigoCiclo),
                formatearFechaCiclo(fechaIntento),
                HtmlUtils.htmlEscape(detalle),
                adjunto == null ? "" : "<p>Se adjunta el informe de aranceles configurados para el ciclo.</p>");

        enviarCorreoAdministradorCiclos(
                destinatario, "Códice SRA - " + titulo + " " + codigoCiclo,
                titulo, contenido, "Aranceles_" + codigoCiclo + ".pdf", adjunto);
    }

    private String formatearFechaCiclo(OffsetDateTime fecha) {
        return fecha.atZoneSameInstant(ZoneId.of("America/El_Salvador"))
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
    }

    private void enviarCorreoAdministradorCiclos(
            String destinatario, String asunto, String titulo, String contenido,
            String nombreAdjunto, byte[] adjunto) {
        if (destinatario == null || destinatario.isBlank()) {
            throw new IllegalStateException(
                    "El administrador de la programación no tiene correo institucional.");
        }

        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, adjunto != null, "UTF-8");
            helper.setTo(destinatario.trim());
            helper.setSubject(asunto);
            helper.setText("""
                    <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                        <div class="email-container">
                            <div class="email-header">
                                <img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA">
                            </div>
                            <div class="email-body">
                                <h2>%s</h2>
                                %s
                                <p>Atentamente,<br><strong>Sistema de Registro Académico - UMA</strong></p>
                            </div>
                            <div class="email-footer">Universidad Modular Abierta (UMA).</div>
                        </div>
                    </body></html>
                    """.formatted(CSS_BASE, HtmlUtils.htmlEscape(titulo), contenido), true);

            if (adjunto != null) {
                helper.addAttachment(nombreAdjunto, new ByteArrayResource(adjunto), "application/pdf");
            }

            mailSender.send(mensaje);
        } catch (MessagingException ex) {
            throw new IllegalStateException("No se pudo preparar el correo de activación del ciclo.", ex);
        }
    }

    // 8. Recordatorio a Docentes (Cierre de Actas)
    @Async
    public void enviarRecordatorioDocenteNotas(String correoDestino, String nombreDocente, String materia, String evaluacion, String fechaLimite, int notasBorrador) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(correoDestino);
            helper.setSubject("⚠️ Códice SRA - Cierre de Actas Próximo");

            String htmlContent = String.format("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">
                            <h2>Cierre de Actas Próximo</h2>
                            <p>Estimado/a docente <strong>%s</strong>,</p>
                            <p>El sistema le notifica que se acerca la fecha límite para el cierre de la evaluación <strong>%s</strong> en la materia de <strong>%s</strong>.</p>
                            
                            <div class="highlight-box" style="border-left-color: #111111;">
                                <p style="margin: 0 0 10px 0;"><strong>Fecha límite de publicación:</strong> %s</p>
                                <p style="margin: 0; color: #b30000; font-weight: bold;">Notas pendientes (Borrador): %d registros</p>
                            </div>
                            
                            <p>Recuerde ingresar al portal docente y dar clic en <strong>"Publicar Activas"</strong>. Las notas en estado "Borrador" no son visibles para los estudiantes ni válidas para el registro académico.</p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body></html>
                """, CSS_BASE, nombreDocente, evaluacion, materia, fechaLimite, notasBorrador);

            helper.setText(htmlContent, true);
            mailSender.send(message);
            log.info("Recordatorio docente enviado a {}", correoDestino);
        } catch (Exception e) {
            log.error("Error al enviar recordatorio docente a {}: {}", correoDestino, e.getMessage());
        }
    }


    // 3. Correo de Boleta de Pre-Matrícula con NPE
    public void enviarBoletaPreMatriculaNpe(
            String correoDestinatario,
            String nombreAspirante,
            String npe,
            BigDecimal monto,
            LocalDate fechaVencimiento) {

        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, true, "UTF-8");

            helper.setTo(correoDestinatario);
            helper.setSubject("Orden de Pre-Matrícula - Universidad Modular Abierta");

            String fechaFormateada = fechaVencimiento.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            // Se asegura el formato de moneda con 2 decimales (ej: 150.00)
            String montoFormateado = String.format("%.2f", monto);

            String htmlContent = String.format("""
                <!DOCTYPE html>
                <html>
                <head>
                    <meta charset="UTF-8">
                    <style>%s</style>
                </head>
                <body>
                    <div class="email-container">
                        <div class="email-header">
                            <img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA">
                        </div>
                        <div class="email-body">
                            <h2>Orden de Pre-Matrícula</h2>
                            <p>Estimado/a <strong>%s</strong>,</p>
                            <p>Tu solicitud de pre-matrícula ha sido registrada exitosamente. Para asegurar tus cupos en los grupos seleccionados, debes efectuar el pago correspondiente antes de la fecha límite.</p>
                            
                            <div class="highlight-box">
                                <p style="margin: 0 0 8px 0;"><strong>Número de Pago Electrónico (NPE):</strong></p>
                                <p style="margin: 0; font-size: 20px; font-weight: bold; letter-spacing: 2px; color: #b30000;">%s</p>
                                <hr style="border: 0; border-top: 1px solid #ddd; margin: 12px 0;">
                                <p style="margin: 0 0 4px 0;"><strong>Monto Total a Cancelar:</strong> $%s</p>
                                <p style="margin: 0; color: #b30000;"><strong>Fecha Límite de Pago:</strong> %s (48 horas hábiles)</p>
                            </div>

                            <p><strong>Instrucciones para Colecturía / Agencias Bancarias:</strong></p>
                            <ol style="padding-left: 20px; margin-top: 10px;">
                                <li>Presenta este correo o tu documento de identidad en ventanilla de Colecturía.</li>
                                <li>Una vez acreditado el pago, el sistema activará tu matrícula y enviará tus credenciales institucionales de acceso a este correo.</li>
                            </ol>

                            <p style="font-size: 13px; color: #6b7280; margin-top: 24px;">
                                <strong>Aviso Importante:</strong> Si el abono no se registra antes del %s, la pre-matrícula y los cupos reservados serán liberados de manera automática.
                            </p>
                            
                            <p style="margin-top: 30px;">Atentamente,<br><strong>Dirección de Admisiones - UMA</strong></p>
                        </div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div>
                </body>
                </html>
                """,
                    CSS_BASE,
                    nombreAspirante,
                    npe,
                    montoFormateado,
                    fechaFormateada,
                    fechaFormateada
            );

            helper.setText(htmlContent, true);
            mailSender.send(mensaje);
            log.info("Correo con NPE despachado con éxito a {}", correoDestinatario);

        } catch (MessagingException e) {
            log.error("Fallo al construir o enviar el correo de boleta NPE a {}: {}", correoDestinatario, e.getMessage(), e);
            throw new RuntimeException("Error en el envío de la notificación de pre-matrícula.", e);
        }
    }

    // 9. Código de verificación de identidad para admisión
    public void enviarCodigoVerificacionAdmision(
            String correoDestino,
            String nombreAspirante,
            String codigo
    ) {
        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper =
                    new MimeMessageHelper(mensaje, true, "UTF-8");

            helper.setTo(correoDestino);
            helper.setSubject(
                    "Código de Verificación de Identidad - Admisiones UMA"
            );

            String htmlContent = String.format("""
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <style>%s</style>
            </head>
            <body>
                <div class="email-container">
                    <div class="email-header">
                        <img
                            src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png"
                            alt="Escudo UMA"
                        >
                    </div>

                    <div class="email-body">
                        <h2>Verificación de Identidad</h2>

                        <p>Estimado/a <strong>%s</strong>,</p>

                        <p>
                            Hemos recibido una solicitud de pre-matrícula
                            asociada a su expediente institucional.
                        </p>

                        <p>
                            Para confirmar su identidad y continuar con
                            el proceso de admisión, introduzca el siguiente
                            código en el formulario:
                        </p>

                        <div style="
                            background-color: #f4f4f7;
                            padding: 25px;
                            text-align: center;
                            border-radius: 8px;
                            margin: 30px 0;
                            border: 1px dashed #cccccc;
                        ">
                            <span style="
                                font-size: 38px;
                                font-weight: 900;
                                letter-spacing: 8px;
                                color: #b30000;
                                font-family: monospace;
                            ">%s</span>
                        </div>

                        <p style="font-size: 14px; color: #666;">
                            Este código es válido durante
                            <strong>10 minutos</strong>.
                        </p>

                        <div class="highlight-box">
                            <p style="margin: 0;">
                                <strong>Importante:</strong>
                                Este código es únicamente para verificar
                                su identidad durante la pre-matrícula.
                                No permite recuperar contraseñas ni
                                modificar su correo personal.
                            </p>
                        </div>

                        <p>
                            Si ya no tiene acceso a este correo, puede
                            actualizarlo desde su cuenta institucional
                            y volver a iniciar el proceso.
                        </p>

                        <p>
                            Si no solicitó esta verificación,
                            ignore este mensaje y no comparta el código.
                        </p>

                        <p style="margin-top: 30px;">
                            Atentamente,<br>
                            <strong>Dirección de Admisiones - UMA</strong>
                        </p>
                    </div>

                    <div class="email-footer">
                        &copy; 2026 Universidad Modular Abierta (UMA).
                        Todos los derechos reservados.
                    </div>
                </div>
            </body>
            </html>
            """,
                    CSS_BASE,
                    nombreAspirante,
                    codigo
            );

            helper.setText(htmlContent, true);
            mailSender.send(mensaje);

            log.info(
                    "Correo de verificación de admisión enviado a {}",
                    correoDestino
            );

        } catch (MessagingException e) {
            log.error(
                    "Error al preparar correo de verificación de admisión",
                    e
            );

            throw new RuntimeException(
                    "No fue posible preparar el correo de verificación.",
                    e
            );
        }
    }


    // 10. Restablecimiento de contraseña desde Administración
    @Async
    public void enviarRestablecimientoAdministrativo(String destinatario, String nombreCompleto, String correoInstitucional, String passwordTemporal) {
        try {
            MimeMessage mensaje = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensaje, true, "UTF-8");

            helper.setTo(destinatario);
            helper.setSubject("Restablecimiento de Contraseña - Administración SRA UMA");

            String htmlContent = String.format("""
                <!DOCTYPE html>
                <html>
                <head>
                    <meta charset="UTF-8">
                    <style>%s</style>
                </head>
                <body>
                    <div class="email-container">
                        <div class="email-header">
                            <img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA">
                        </div>

                        <div class="email-body">
                            <h2>Restablecimiento de Contraseña</h2>

                            <p>Estimado/a <strong>%s</strong>,</p>

                            <p>Le informamos que el Departamento de Administración ha realizado el restablecimiento de la contraseña de su cuenta en el <strong>Sistema de Registro Académico (SRA)</strong> de la Universidad Modular Abierta.</p>

                            <p>Para acceder nuevamente a la plataforma, utilice las siguientes credenciales:</p>

                            <div class="highlight-box">
                                <p style="margin: 0 0 12px 0;"><strong>Correo Institucional:</strong> <span style="color: #0056b3;">%s</span></p>
                                <p style="margin: 0;"><strong>Contraseña Temporal:</strong> <span style="font-family: monospace; font-size: 18px; font-weight: bold; color: #b30000; background-color: #f0f0f0; padding: 4px 8px; border-radius: 4px;">%s</span></p>
                            </div>

                            <div style="background-color: #fff8e6; border-left: 4px solid #d97706; padding: 15px; margin: 20px 0; border-radius: 4px;">
                                <p style="margin: 0; color: #754600;"><strong>Cambio obligatorio de contraseña</strong></p>
                                <p style="margin: 8px 0 0 0; color: #754600;">Por motivos de seguridad, al iniciar sesión deberá establecer una nueva contraseña personal antes de continuar utilizando el sistema.</p>
                            </div>

                            <p><strong>Recomendaciones de seguridad:</strong></p>
                            <ul style="padding-left: 20px;">
                                <li>No comparta su contraseña temporal con otras personas.</li>
                                <li>Establezca una contraseña nueva y diferente a las utilizadas anteriormente.</li>
                                <li>Si no reconoce este restablecimiento, comuníquese inmediatamente con Administración.</li>
                            </ul>

                            <p>Este mensaje ha sido generado automáticamente por el Sistema de Registro Académico.</p>

                            <p style="margin-top: 30px;">Atentamente,<br><strong>Dirección de Tecnologías - UMA</strong></p>
                        </div>

                        <div class="email-footer">
                            &copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.
                        </div>
                    </div>
                </body>
                </html>
                """, CSS_BASE, nombreCompleto, correoInstitucional, passwordTemporal);

            helper.setText(htmlContent, true);
            mailSender.send(mensaje);

            log.info("Correo de restablecimiento administrativo enviado a: {}", destinatario);

        } catch (Exception e) {
            log.error("Error al enviar restablecimiento administrativo a {}", destinatario, e);
            throw new RuntimeException("No fue posible enviar el correo de restablecimiento administrativo.", e);
        }
    }

    public void enviarResolucionSolicitudesCalificacion(String destinatario, String nombreDocente, String materia,
            String grupo, String ciclo, String evaluacion, boolean aprobada, String observacion,
            java.util.List<EstudianteResolucion> estudiantes) {
        String titulo = aprobada ? "Solicitud de Modificación Aprobada" : "Solicitud de Modificación Rechazada";
        String nombre = escaparHtml(nombreDocente);
        String cicloEscapado = escaparHtml(ciclo);
        String decision = aprobada ? "Aprobada (habilitada por 48 horas)" : "Rechazada";
        String nota = observacion == null || observacion.isBlank() ? "Sin observación." : escaparHtml(observacion.trim());
        StringBuilder filas = new StringBuilder();
        if (estudiantes == null || estudiantes.isEmpty()) {
            filas.append("<tr><td colspan=\"2\">No se incluyeron estudiantes.</td></tr>");
        } else {
            for (EstudianteResolucion estudiante : estudiantes) {
                filas.append("<tr><td>").append(escaparHtml(estudiante.carnet())).append("</td><td>")
                        .append(escaparHtml(estudiante.nombreCompleto())).append("</td></tr>");
            }
        }
        String body = """
                <h2>%s</h2>
                <p>Estimado/a <strong>%s,</strong></p>
                <p>Administración Académica ha emitido la resolución de su solicitud de modificación de calificaciones.</p>
                <div class="highlight-box">
                    <p><strong>Materia y Grupo:</strong> %s — %s (Ciclo académico: %s)</p>
                    <p><strong>Evaluación:</strong> %s</p>
                    <p><strong>Resolución:</strong> %s</p>
                    <p><strong>Observación administrativa:</strong> %s</p>
                    <p><strong>Estudiantes incluidos:</strong></p>
                    <table style="width:100%%; border-collapse:collapse; background:#fff;">
                        <thead><tr style="background:#f4f5f7;"><th style="text-align:left;padding:8px;border-bottom:1px solid #ddd;">Carnet</th>
                        <th style="text-align:left;padding:8px;border-bottom:1px solid #ddd;">Nombre completo</th></tr></thead>
                        <tbody>%s</tbody>
                    </table>
                </div>
                <p>Atentamente,<br><strong>Administración Académica - UMA</strong></p>
                """.formatted(escaparHtml(titulo), nombre, escaparHtml(materia), escaparHtml(grupo), cicloEscapado,
                escaparHtml(evaluacion), escaparHtml(decision), nota, filas);
        enviarCorreoInstitucionalHtml(destinatario, titulo, body);
    }

    private void enviarCorreoInstitucionalHtml(String destinatario, String asunto, String bodyHtml) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(destinatario);
            helper.setSubject("Códice SRA - " + asunto);
            helper.setText("""
                    <!DOCTYPE html><html><head><meta charset="UTF-8"><style>%s</style></head><body>
                    <div class="email-container">
                        <div class="email-header"><img src="https://www.uma.edu.sv/regionales/san-miguel/assets/logo25.png" alt="Escudo UMA"></div>
                        <div class="email-body">%s</div>
                        <div class="email-footer">&copy; 2026 Universidad Modular Abierta (UMA). Todos los derechos reservados.</div>
                    </div></body></html>
                    """.formatted(CSS_BASE, bodyHtml), true);
            mailSender.send(message);
        } catch (MessagingException e) {
            log.error("No se pudo enviar la resolución de solicitud a {}: {}", destinatario, e.getMessage());
        }
    }

    private String escaparHtml(String value) { return HtmlUtils.htmlEscape(value == null ? "" : value); }

    public record EstudianteResolucion(String carnet, String nombreCompleto) {}

}
