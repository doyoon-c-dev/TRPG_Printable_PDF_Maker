package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.controller;

import com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service.PageCalculationService;
import com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service.PdfGenerationService;
import com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service.PdfMergeService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PdfControllerTest {

    private final PdfController controller = new PdfController(
            new PdfGenerationService(new PageCalculationService()), new PdfMergeService());

    @Test
    void downloadsAllPagesInUploadOrder() throws Exception {
        byte[] response = MockMvcBuilders.standaloneSetup(controller).build()
                .perform(multipart("/api/pdfs/merge")
                        .file(pdf("first.pdf", 100, 200))
                        .file(pdf("second.pdf", 300)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"merged-maps.pdf\""))
                .andReturn().getResponse().getContentAsByteArray();

        try (PDDocument merged = Loader.loadPDF(response)) {
            assertThat(merged.getNumberOfPages()).isEqualTo(3);
            assertThat(merged.getPage(0).getMediaBox().getWidth()).isEqualTo(100);
            assertThat(merged.getPage(1).getMediaBox().getWidth()).isEqualTo(200);
            assertThat(merged.getPage(2).getMediaBox().getWidth()).isEqualTo(300);
        }
    }

    @Test
    void rejectsInvalidPdf() throws Exception {
        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(multipart("/api/pdfs/merge")
                        .file(pdf("valid.pdf", 100))
                        .file(new MockMultipartFile("files", "invalid.pdf", "application/pdf", new byte[]{1})))
                .andExpect(status().isBadRequest());
    }

    private MockMultipartFile pdf(String name, int... pageWidths) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int width : pageWidths) {
                document.addPage(new PDPage(new PDRectangle(width, 100)));
            }
            document.save(output);
            return new MockMultipartFile("files", name, "application/pdf", output.toByteArray());
        }
    }
}
