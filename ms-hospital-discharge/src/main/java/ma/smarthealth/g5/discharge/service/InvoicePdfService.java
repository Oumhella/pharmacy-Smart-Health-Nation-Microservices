package ma.smarthealth.g5.discharge.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import ma.smarthealth.g5.discharge.dto.InvoiceLineDto;
import ma.smarthealth.g5.discharge.dto.InvoiceResponseDto;
import ma.smarthealth.g5.discharge.dto.PatientSummaryDto;
import ma.smarthealth.g5.discharge.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
public class InvoicePdfService {

    private static final Color NAVY = new Color(9, 26, 50);
    private static final Color BLUE = new Color(29, 112, 184);
    private static final Color SLATE_BG = new Color(248, 250, 252);
    private static final Color ICE_BLUE = new Color(235, 244, 255);
    private static final Color BORDER = new Color(226, 232, 240);
    private static final Color MUTED = new Color(100, 116, 139);
    private static final Color MINT_BG = new Color(230, 247, 240);
    private static final Color MINT_TEXT = new Color(15, 118, 110);

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        .withZone(ZoneId.of("Africa/Casablanca"));

    public byte[] renderInvoicePdf(InvoiceResponseDto invoice, PatientSummaryDto patient) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleWhite = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Color.WHITE);
            Font subWhite = FontFactory.getFont(FontFactory.HELVETICA, 9, new Color(203, 213, 225));
            Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, BLUE);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, MUTED);
            Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, NAVY);
            Font boldNavy = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, NAVY);
            Font totalFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, NAVY);

            // 1. Navy Header Banner
            PdfPTable header = new PdfPTable(2);
            header.setWidthPercentage(100);
            header.setWidths(new float[]{62f, 38f});

            PdfPCell leftHeader = new PdfPCell();
            leftHeader.setBackgroundColor(NAVY);
            leftHeader.setPadding(16);
            leftHeader.setBorder(Rectangle.NO_BORDER);
            leftHeader.addElement(new Paragraph("ACCUEIL & GESTION DES SORTIES", subWhite));
            leftHeader.addElement(new Paragraph("FACTURE DE SORTIE", titleWhite));
            leftHeader.addElement(new Paragraph("Établissement : " + invoice.hospitalId(), subWhite));
            header.addCell(leftHeader);

            PdfPCell rightHeader = new PdfPCell();
            rightHeader.setBackgroundColor(NAVY);
            rightHeader.setPadding(16);
            rightHeader.setBorder(Rectangle.NO_BORDER);
            rightHeader.setHorizontalAlignment(Element.ALIGN_RIGHT);
            Paragraph numP = new Paragraph(invoice.invoiceNumber(), titleWhite);
            numP.setAlignment(Element.ALIGN_RIGHT);
            Paragraph dateP = new Paragraph("Émise le : " + DATE_FMT.format(invoice.issuedAt()), subWhite);
            dateP.setAlignment(Element.ALIGN_RIGHT);
            Paragraph statusP = new Paragraph("Statut : " + invoice.status().name(), subWhite);
            statusP.setAlignment(Element.ALIGN_RIGHT);
            rightHeader.addElement(numP);
            rightHeader.addElement(dateP);
            rightHeader.addElement(statusP);
            header.addCell(rightHeader);

            doc.add(header);

            // Thin clinical blue accent bar
            PdfPTable accentBar = new PdfPTable(1);
            accentBar.setWidthPercentage(100);
            PdfPCell barCell = new PdfPCell(new Phrase(""));
            barCell.setFixedHeight(4f);
            barCell.setBackgroundColor(BLUE);
            barCell.setBorder(Rectangle.NO_BORDER);
            accentBar.addCell(barCell);
            accentBar.setSpacingAfter(16);
            doc.add(accentBar);

            // 2. Patient & Stay Info Grid
            PdfPTable infoGrid = new PdfPTable(2);
            infoGrid.setWidthPercentage(100);
            infoGrid.setWidths(new float[]{50f, 50f});
            infoGrid.setSpacingAfter(18);

            PdfPCell patientBox = styledBoxCell();
            patientBox.addElement(new Paragraph("PATIENT", sectionFont));
            String fullName = patient != null ? (patient.prenom() + " " + patient.nom()) : "Patient DPI";
            patientBox.addElement(new Paragraph(fullName, boldNavy));
            patientBox.addElement(new Paragraph("INS : " + invoice.patientIns(), valueFont));
            if (patient != null && patient.birthDate() != null && !patient.birthDate().isBlank()) {
                patientBox.addElement(new Paragraph("Date de naissance : " + patient.birthDate(), valueFont));
            }
            infoGrid.addCell(patientBox);

            PdfPCell stayBox = styledBoxCell();
            stayBox.addElement(new Paragraph("DOSSIER & PRISE EN CHARGE", sectionFont));
            stayBox.addElement(new Paragraph("Dossier de sortie : #" + invoice.dischargeId(), boldNavy));
            stayBox.addElement(new Paragraph("Séjour (Encounter) : " + invoice.encounterId(), valueFont));
            stayBox.addElement(new Paragraph("Agent facturation : " + invoice.issuedBy(), valueFont));
            infoGrid.addCell(stayBox);

            doc.add(infoGrid);

            // 3. Itemized Lines Table
            PdfPTable table = new PdfPTable(5);
            table.setWidthPercentage(100);
            table.setWidths(new float[]{16f, 42f, 10f, 16f, 16f});
            table.setSpacingAfter(16);

            addTableHeader(table, "Code", labelFont, Element.ALIGN_LEFT);
            addTableHeader(table, "Prestation / Acte", labelFont, Element.ALIGN_LEFT);
            addTableHeader(table, "Qté", labelFont, Element.ALIGN_CENTER);
            addTableHeader(table, "Prix U.", labelFont, Element.ALIGN_RIGHT);
            addTableHeader(table, "Montant", labelFont, Element.ALIGN_RIGHT);

            for (InvoiceLineDto line : invoice.lines()) {
                addTableCell(table, line.itemCode(), valueFont, Element.ALIGN_LEFT);
                addTableCell(table, line.label(), valueFont, Element.ALIGN_LEFT);
                addTableCell(table, String.valueOf(line.quantity()), valueFont, Element.ALIGN_CENTER);
                addTableCell(table, line.unitPrice() + " " + invoice.currency(), valueFont, Element.ALIGN_RIGHT);
                addTableCell(table, line.lineTotal() + " " + invoice.currency(), boldNavy, Element.ALIGN_RIGHT);
            }
            doc.add(table);

            // 4. Totals Box
            PdfPTable totalsWrapper = new PdfPTable(2);
            totalsWrapper.setWidthPercentage(100);
            totalsWrapper.setWidths(new float[]{55f, 45f});

            PdfPCell noteCell = new PdfPCell();
            noteCell.setBorder(Rectangle.NO_BORDER);
            noteCell.setPadding(8);
            Font mintFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, MINT_TEXT);
            Paragraph badge = new Paragraph("Facture de sortie validée — prête pour transmission.", mintFont);
            noteCell.addElement(badge);
            noteCell.addElement(new Paragraph("Tarifs de démonstration configurables. Ne pas utiliser comme tarif hospitalier contractuel.", labelFont));
            totalsWrapper.addCell(noteCell);

            PdfPTable totals = new PdfPTable(2);
            totals.setWidths(new float[]{55f, 45f});
            addTotalRow(totals, "TOTAL FACTURE", invoice.totalAmount() + " " + invoice.currency(), totalFont, ICE_BLUE);

            PdfPCell totalsCell = new PdfPCell(totals);
            totalsCell.setBorderColor(BORDER);
            totalsCell.setBorderWidth(1f);
            totalsCell.setPadding(0);
            totalsWrapper.addCell(totalsCell);

            doc.add(totalsWrapper);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "PDF_GENERATION_ERROR", "Impossible de générer le PDF de la facture.");
        }
    }

    private PdfPCell styledBoxCell() {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(SLATE_BG);
        cell.setBorderColor(BORDER);
        cell.setBorderWidth(1f);
        cell.setPadding(12);
        return cell;
    }

    private void addTableHeader(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(SLATE_BG);
        cell.setBorderColor(BORDER);
        cell.setPadding(8);
        cell.setHorizontalAlignment(align);
        table.addCell(cell);
    }

    private void addTableCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorderColor(BORDER);
        cell.setPadding(8);
        cell.setHorizontalAlignment(align);
        table.addCell(cell);
    }

    private void addTotalRow(PdfPTable table, String label, String value, Font font, Color bg) {
        PdfPCell l = new PdfPCell(new Phrase(label, font));
        l.setBackgroundColor(bg);
        l.setBorderColor(BORDER);
        l.setPadding(8);
        PdfPCell v = new PdfPCell(new Phrase(value, font));
        v.setBackgroundColor(bg);
        v.setBorderColor(BORDER);
        v.setPadding(8);
        v.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(l);
        table.addCell(v);
    }
}
