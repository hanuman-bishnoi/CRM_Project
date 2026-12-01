package com.agency.crm.common.pdf;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.io.ByteArrayOutputStream;
import java.util.Map;

/**
 * HTML to PDF with Thymeleaf plus OpenHTMLtoPDF (blueprint section 2: free, no
 * licensed library). Used for GST invoices, quotations and payslips.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PdfService {

    private final TemplateEngine templateEngine;

    /**
     * Renders {@code templates/pdf/<template>.html} with the given model.
     *
     * @param template template name without the folder or extension
     */
    public byte[] render(String template, Map<String, Object> model) {
        Context context = new Context();
        context.setVariables(model);
        String html = templateEngine.process("pdf/" + template, context);
        return toPdf(html);
    }

    public byte[] toPdf(String html) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withHtmlContent(html, null);
            builder.toStream(output);
            builder.run();
            return output.toByteArray();
        } catch (Exception ex) {
            log.error("PDF rendering failed", ex);
            throw new IllegalStateException("Could not generate the PDF", ex);
        }
    }
}
