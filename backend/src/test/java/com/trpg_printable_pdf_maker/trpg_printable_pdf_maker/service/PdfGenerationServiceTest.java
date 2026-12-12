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
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PdfGenerationServiceTest {

    @Test
    void appliesJpegOrientationBeforeSplittingPages() throws Exception {
        BufferedImage raw = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        var graphics = raw.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, 20, 20);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(20, 0, 20, 20);
        graphics.dispose();

        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(raw, "jpeg", jpeg);
        byte[] bytes = jpeg.toByteArray();
        ByteArrayOutputStream orientedJpeg = new ByteArrayOutputStream();
        int afterJfif = 4 + ((bytes[4] & 0xff) << 8) + (bytes[5] & 0xff);
        orientedJpeg.write(bytes, 0, afterJfif);
        orientedJpeg.write(new byte[]{
                (byte) 0xff, (byte) 0xe1, 0, 34, 'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1,
                1, 18, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0
        });
        orientedJpeg.write(bytes, afterJfif, bytes.length - afterJfif);

        PdfGenerationService service = new PdfGenerationService(new PageCalculationService());
        PdfGenerationService.Result result = service.generate(
                new MockMultipartFile("file", "portrait.jpg", "image/jpeg", orientedJpeg.toByteArray()),
                new PdfGenerationService.Request(20, 40, new PdfGenerationService.Settings(
                        true, 0, 0, 0, 0, 20, 20, false, 0, "#000000", 1, 100)));

        try (PDDocument document = Loader.loadPDF(Base64.getDecoder().decode(result.pdfBase64()))) {
            assertThat(document.getNumberOfPages()).isEqualTo(2);
            int[] expectedColors = {0xff0000, 0x0000ff};
            for (int index = 0; index < expectedColors.length; index++) {
                var resources = document.getPage(index).getResources();
                var image = (PDImageXObject) resources.getXObject(resources.getXObjectNames().iterator().next());
                int rgb = image.getImage().getRGB(10, 10);
                assertThat(rgb & 0xf0f0f0).isEqualTo(expectedColors[index] & 0xf0f0f0);
            }
        }
    }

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
