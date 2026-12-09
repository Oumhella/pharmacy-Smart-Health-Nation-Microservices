package ma.smarthealth.g5.discharge.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.dto.GenerateInvoiceRequest;
import ma.smarthealth.g5.discharge.dto.InvoiceResponseDto;
import ma.smarthealth.g5.discharge.dto.PatientSummaryDto;
import ma.smarthealth.g5.discharge.security.ReceptionistContext;
import ma.smarthealth.g5.discharge.security.ReceptionistContextProvider;
import ma.smarthealth.g5.discharge.service.InvoiceGenerationService;
import ma.smarthealth.g5.discharge.service.InvoicePdfService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reception")
public class InvoiceController {

    private final InvoiceGenerationService invoiceGenerationService;
    private final InvoicePdfService invoicePdfService;
    private final G4DpiClient g4DpiClient;
    private final ReceptionistContextProvider contextProvider;

    public InvoiceController(
        InvoiceGenerationService invoiceGenerationService,
        InvoicePdfService invoicePdfService,
        G4DpiClient g4DpiClient,
        ReceptionistContextProvider contextProvider
    ) {
        this.invoiceGenerationService = invoiceGenerationService;
        this.invoicePdfService = invoicePdfService;
        this.g4DpiClient = g4DpiClient;
        this.contextProvider = contextProvider;
    }

    @GetMapping("/invoices")
    public List<InvoiceResponseDto> listInvoices(HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return invoiceGenerationService.listInvoices(ctx);
    }

    @PostMapping("/discharges/{id}/invoice")
    public InvoiceResponseDto generateInvoice(
        @PathVariable Long id,
        @Valid @RequestBody(required = false) GenerateInvoiceRequest body,
        HttpServletRequest request
    ) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return invoiceGenerationService.generateOrGetInvoice(id, body, ctx);
    }

    @GetMapping("/discharges/{id}/invoice")
    public InvoiceResponseDto getDischargeInvoice(@PathVariable Long id, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return invoiceGenerationService.getInvoiceByDischargeId(id, ctx);
    }

    @GetMapping("/invoices/{invoiceId}")
    public InvoiceResponseDto getInvoiceById(@PathVariable Long invoiceId, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return invoiceGenerationService.getInvoiceById(invoiceId, ctx);
    }

    @GetMapping("/discharges/{id}/invoice/pdf")
    public ResponseEntity<byte[]> downloadDischargeInvoicePdf(@PathVariable Long id, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        InvoiceResponseDto invoice = invoiceGenerationService.getInvoiceByDischargeId(id, ctx);
        return buildPdfResponse(invoice);
    }

    @GetMapping("/invoices/{invoiceId}/pdf")
    public ResponseEntity<byte[]> downloadInvoicePdf(@PathVariable Long invoiceId, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        InvoiceResponseDto invoice = invoiceGenerationService.getInvoiceById(invoiceId, ctx);
        return buildPdfResponse(invoice);
    }

    private ResponseEntity<byte[]> buildPdfResponse(InvoiceResponseDto invoice) {
        PatientSummaryDto patient = g4DpiClient.findPatientByIns(invoice.patientIns()).orElse(null);
        byte[] pdfBytes = invoicePdfService.renderInvoicePdf(invoice, patient);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
            ContentDisposition.inline().filename(invoice.invoiceNumber() + ".pdf").build()
        );
        return ResponseEntity.ok().headers(headers).body(pdfBytes);
    }
}
