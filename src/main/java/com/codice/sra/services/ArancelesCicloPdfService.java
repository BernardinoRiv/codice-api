package com.codice.sra.services;

import com.codice.sra.exceptions.GrupoException;
import com.codice.sra.models.Ciclo;
import com.codice.sra.models.ConceptoCobro;
import com.codice.sra.repositories.CicloRepository;
import com.codice.sra.repositories.ConceptoCobroRepository;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class ArancelesCicloPdfService {

    private static final Color ROJO_UMA = new Color(179, 0, 0);
    private static final ZoneId ZONA_EL_SALVADOR = ZoneId.of("America/El_Salvador");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final CicloRepository cicloRepository;
    private final ConceptoCobroRepository conceptoCobroRepository;

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public byte[] generarInforme(Long idCiclo) {
        Ciclo ciclo = cicloRepository.findById(idCiclo)
                .orElseThrow(() -> GrupoException.noEncontrado("Ciclo no encontrado con ID: " + idCiclo));

        List<ConceptoCobro> conceptos = conceptoCobroRepository.findByCiclo_IdCiclo(idCiclo)
                .stream()
                .sorted(Comparator.comparing(
                        concepto -> concepto.getTipoCobro().getTipoCobro(),
                        String.CASE_INSENSITIVE_ORDER))
                .toList();

        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        Document documento = new Document(PageSize.A4, 40, 40, 40, 40);

        try {
            PdfWriter.getInstance(documento, salida);
            documento.open();

            Font titulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, ROJO_UMA);
            Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
            Font encabezado = FontFactory.getFont(
                    FontFactory.HELVETICA_BOLD, 10, Color.WHITE);

            documento.add(new Paragraph("Universidad Modular Abierta", titulo));
            documento.add(new Paragraph("Informe de aranceles del ciclo " + ciclo.getCodigoCiclo(), titulo));
            documento.add(new Paragraph("Vigencia: "
                    + ciclo.getFechaInicio().format(FORMATO_FECHA) + " al "
                    + ciclo.getFechaFin().format(FORMATO_FECHA), normal));
            documento.add(new Paragraph("Fecha de emisión: "
                    + LocalDate.now(ZONA_EL_SALVADOR).format(FORMATO_FECHA), normal));
            documento.add(new Paragraph("Conceptos configurados: " + conceptos.size(), normal));

            PdfPTable tabla = new PdfPTable(new float[]{5, 2, 2});
            tabla.setWidthPercentage(100);
            tabla.setSpacingBefore(14);
            tabla.setHeaderRows(1);

            for (String columna : List.of("Concepto", "Monto base", "Estado")) {
                PdfPCell celda = new PdfPCell(new Phrase(columna, encabezado));
                celda.setBackgroundColor(ROJO_UMA);
                celda.setPadding(7);
                tabla.addCell(celda);
            }

            if (conceptos.isEmpty()) {
                PdfPCell celda = new PdfPCell(new Phrase("Sin aranceles configurados.", normal));
                celda.setColspan(3);
                celda.setPadding(7);
                tabla.addCell(celda);
            }

            for (ConceptoCobro concepto : conceptos) {
                tabla.addCell(new Phrase(concepto.getTipoCobro().getTipoCobro(), normal));

                PdfPCell monto = new PdfPCell(new Phrase(
                        String.format(Locale.US, "$%,.2f", concepto.getMontoBase()), normal));
                monto.setHorizontalAlignment(Element.ALIGN_RIGHT);
                tabla.addCell(monto);

                tabla.addCell(new Phrase(
                        Boolean.TRUE.equals(concepto.getActivo()) ? "Activo" : "Inactivo", normal));
            }

            documento.add(tabla);
        } finally {
            documento.close();
        }

        return salida.toByteArray();
    }
}
