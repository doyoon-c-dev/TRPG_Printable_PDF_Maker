package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

@Service
public class PdfMergeService {

    public byte[] merge(List<MultipartFile> files) throws IOException {
        if (files.size() < 2) {
            throw new IllegalArgumentException("Select at least two PDFs to merge.");
        }

        PDFMergerUtility merger = new PDFMergerUtility();
        try (PDDocument mergedPdf = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (MultipartFile file : files) {
                if (file.isEmpty()) {
                    throw new IllegalArgumentException("A PDF file is empty.");
                }

                byte[] contents = file.getBytes();
                try (PDDocument source = Loader.loadPDF(contents)) {
                    if (source.getNumberOfPages() == 0) {
                        throw new IllegalArgumentException("A PDF file has no pages.");
                    }
                    merger.appendDocument(mergedPdf, source);
                } catch (IOException error) {
                    throw new IllegalArgumentException("A PDF file could not be read or merged.", error);
                }
            }

            mergedPdf.save(output);
            return output.toByteArray();
        }
    }
}
