package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PdfGenerationServiceTest {

    @ParameterizedTest
    @ValueSource(strings = {"rgba(255, 0, 0, 0.5)", "#ff000080"})
    void rendersTranslucentGridColors(String color) throws Exception {
        PdfGenerationService service = new PdfGenerationService(new PageCalculationService());
        PdfGenerationService.Result result = service.generate(imageFile(32, 32), new PdfGenerationService.Request(
                32, 32, new PdfGenerationService.Settings(
                        true, 0, 0, 0, 0, 32, 32, true, 16, color, 4, 100
                )
        ));

        byte[] preview = Base64.getDecoder().decode(result.previewBase64());
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(preview));
        assertThat(image.getRGB(16, 8) & 0xFFFFFF).isEqualTo(0x800000);
    }

    @Test
    void placesPixelsAtTheSamePhysicalSizeInBothUnits() throws Exception {
        MockMultipartFile file = imageFile(300, 150);
        PdfGenerationService service = new PdfGenerationService(new PageCalculationService());
        for (boolean isPx : new boolean[]{true, false}) {
            double paper = isPx ? 600 : 50.8;
            PdfGenerationService.Result result = service.generate(file, new PdfGenerationService.Request(
                    300, 150, new PdfGenerationService.Settings(
                            isPx, 0, 0, 0, 0, paper, paper, false, 0, "#000000", 1, 100
                    )
            ));

            try (PDDocument document = Loader.loadPDF(Base64.getDecoder().decode(result.pdfBase64()))) {
                assertThat(document.getNumberOfPages()).isEqualTo(1);
                var page = document.getPage(0);
                assertThat(page.getMediaBox().getWidth()).isCloseTo(144, within(0.001f));
                List<Object> tokens = new PDFStreamParser(page).parse();
                int matrixIndex = tokens.indexOf(Operator.getOperator("cm"));
                assertThat(matrixIndex).isGreaterThanOrEqualTo(6);
                assertThat(((COSNumber) tokens.get(matrixIndex - 6)).floatValue()).isCloseTo(72, within(0.001f));
                assertThat(((COSNumber) tokens.get(matrixIndex - 3)).floatValue()).isCloseTo(36, within(0.001f));
            }
        }
    }

    @Test
    void cropsFractionalPagesAtSharedPixelEdges() throws Exception {
        PdfGenerationService service = new PdfGenerationService(new PageCalculationService());
        PdfGenerationService.Result result = service.generate(imageFile(7, 3), new PdfGenerationService.Request(
                7, 6, new PdfGenerationService.Settings(
                        true, 0, 0, 0, 0, 2.4, 3, false, 0, "#000000", 1, 100
                )
        ));

        try (PDDocument document = Loader.loadPDF(Base64.getDecoder().decode(result.pdfBase64()))) {
            List<Integer> widths = new ArrayList<>();
            List<Integer> heights = new ArrayList<>();
            for (var page : document.getPages()) {
                for (var name : page.getResources().getXObjectNames()) {
                    var image = (PDImageXObject) page.getResources().getXObject(name);
                    widths.add(image.getWidth());
                    heights.add(image.getHeight());
                }
            }
            assertThat(widths).containsExactly(2, 3, 2, 2, 3, 2);
            assertThat(heights).containsExactly(2, 2, 2, 1, 1, 1);
        }
    }

    private MockMultipartFile imageFile(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return new MockMultipartFile("file", "map.png", "image/png", bytes.toByteArray());
    }

    @Test
    void generatesPdfAndPreviewFromAnImage() throws Exception {
        MockMultipartFile file = imageFile(1000, 1000);

        PdfGenerationService service = new PdfGenerationService(new PageCalculationService());
        PdfGenerationService.Result result = service.generate(
                file,
                new PdfGenerationService.Request(
                        1000,
                        1000,
                        new PdfGenerationService.Settings(
                                true,
                                10,
                                10,
                                10,
                                10,
                                2480,
                                3508,
                                true,
                                300,
                                "#000000",
                                10,
                                100
                        )
                )
        );

        assertThat(result.pdfBase64()).isNotBlank();
        assertThat(result.previewBase64()).isNotBlank();

                try (PDDocument document = Loader.loadPDF(Base64.getDecoder().decode(result.pdfBase64()))) {
                        assertThat(document.getNumberOfPages()).isEqualTo(1);
                }
    }
}
