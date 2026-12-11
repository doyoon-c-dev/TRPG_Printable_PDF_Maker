package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.controller;

import com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service.PdfGenerationService;
import com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service.PdfMergeService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/pdfs")
public class PdfController {

    private final PdfGenerationService pdfGenerationService;
    private final PdfMergeService pdfMergeService;

    public PdfController(PdfGenerationService pdfGenerationService, PdfMergeService pdfMergeService) {
        this.pdfGenerationService = pdfGenerationService;
        this.pdfMergeService = pdfMergeService;
    }

    @PostMapping(
            value = "/generate",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<PdfGenerationService.Result> generate(
            @RequestPart("file") MultipartFile file,
            @RequestPart("request") PdfGenerationService.Request request
    ) throws IOException {
        return ResponseEntity.ok(pdfGenerationService.generate(file, request));
    }

    @PostMapping(value = "/merge", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> merge(@RequestPart("files") List<MultipartFile> files) throws IOException {
        byte[] mergedPdf = pdfMergeService.merge(files);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("merged-maps.pdf").build().toString())
                .body(mergedPdf);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail invalidRequest(IllegalArgumentException error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, error.getMessage());
    }
}
