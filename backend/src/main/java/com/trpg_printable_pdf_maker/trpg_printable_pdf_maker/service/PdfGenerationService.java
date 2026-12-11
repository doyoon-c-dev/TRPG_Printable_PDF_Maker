package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;

@Service
public class PdfGenerationService {

    private static final double DEFAULT_DPI = 300.0;
    private static final double POINTS_PER_MM = 72.0 / 25.4;

    private final PageCalculationService pageCalculationService;

    public PdfGenerationService(PageCalculationService pageCalculationService) {
        this.pageCalculationService = pageCalculationService;
    }

    public Result generate(MultipartFile file, Request request) throws IOException {
        BufferedImage image = ImageIO.read(file.getInputStream());
        if (image == null) {
            throw new IllegalArgumentException("지원하지 않는 이미지입니다.");
        }

        Settings settings = request.settings();
        if (settings == null) {
            throw new IllegalArgumentException("PDF 생성 설정이 필요합니다.");
        }
        double imageScaleX = image.getWidth() / request.imageWidth();
        double imageScaleY = image.getHeight() / request.imageHeight();
        double scaleFactor = settings.scale() * 0.01;
        double marginTopMm = toMm(settings.marginTop(), settings.isPx());
        double marginLeftMm = toMm(settings.marginLeft(), settings.isPx());
        double paperWidthMm = toMm(settings.paperWidth(), settings.isPx());
        double paperHeightMm = toMm(settings.paperHeight(), settings.isPx());
        double printableWidth = toPx(settings.paperWidth() - (settings.marginLeft() + settings.marginRight()), settings.isPx()) / scaleFactor;
        double printableHeight = toPx(settings.paperHeight() - (settings.marginTop() + settings.marginBottom()), settings.isPx()) / scaleFactor;

        if (!Double.isFinite(scaleFactor) || scaleFactor <= 0 || printableWidth <= 0 || printableHeight <= 0
                || !Double.isFinite(imageScaleX) || imageScaleX <= 0
                || !Double.isFinite(imageScaleY) || imageScaleY <= 0) {
            throw new IllegalArgumentException("PDF 생성 설정이 올바르지 않습니다.");
        }

        double gridSize = toPx(settings.gridSize(), settings.isPx()) / scaleFactor;
        List<PageCalculationService.Page> pages = pageCalculationService.calculate(
                new PageCalculationService.Request(
                        request.imageWidth(),
                        request.imageHeight(),
                        gridSize,
                        printableWidth,
                        printableHeight,
                        settings.isGrid()
                )
        );

        if (pages.isEmpty()) {
            throw new IllegalArgumentException("생성할 페이지가 없습니다.");
        }
        Color gridColor = settings.isGrid() ? parseGridColor(settings.gridPenColor()) : null;

        byte[] pdfBytes;
        byte[] previewBytes = null;
        try (PDDocument document = new PDDocument()) {
            for (PageCalculationService.Page page : pages) {
                BufferedImage cropped = crop(image, page, imageScaleX, imageScaleY);
                if (gridColor != null) {
                    drawGrid(cropped, page, gridSize, settings, gridColor);
                }

                byte[] pageImage = toPng(cropped);
                if (previewBytes == null) {
                    previewBytes = pageImage;
                }

                PDPage pdfPage = new PDPage(new PDRectangle(
                        (float) (paperWidthMm * POINTS_PER_MM),
                        (float) (paperHeightMm * POINTS_PER_MM)
                ));
                document.addPage(pdfPage);

                float outputWidth = (float) (toMm(page.sourceWidth() * scaleFactor, true) * POINTS_PER_MM);
                float outputHeight = (float) (toMm(page.sourceHeight() * scaleFactor, true) * POINTS_PER_MM);
                float marginLeft = (float) (marginLeftMm * POINTS_PER_MM);
                float marginTop = (float) (marginTopMm * POINTS_PER_MM);

                PDImageXObject imageObject = LosslessFactory.createFromImage(document, cropped);
                try (PDPageContentStream content = new PDPageContentStream(document, pdfPage)) {
                    content.drawImage(
                            imageObject,
                            marginLeft,
                            pdfPage.getMediaBox().getHeight() - marginTop - outputHeight,
                            outputWidth,
                            outputHeight
                    );
                }
            }

            try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                document.save(output);
                pdfBytes = output.toByteArray();
            }
        }

        return new Result(
                Base64.getEncoder().encodeToString(pdfBytes),
                Base64.getEncoder().encodeToString(previewBytes)
        );
    }

    private BufferedImage crop(BufferedImage image, PageCalculationService.Page page, double imageScaleX, double imageScaleY) {
        // Round shared edges so neighboring crops use the same pixel boundary.
        int sourceX = (int) Math.min(image.getWidth() - 1, Math.round(page.sourceX() * imageScaleX));
        int sourceY = (int) Math.min(image.getHeight() - 1, Math.round(page.sourceY() * imageScaleY));
        int right = (int) Math.min(image.getWidth(), Math.round((page.sourceX() + page.sourceWidth()) * imageScaleX));
        int bottom = (int) Math.min(image.getHeight(), Math.round((page.sourceY() + page.sourceHeight()) * imageScaleY));

        // A real slice can be narrower than one raster pixel.
        return image.getSubimage(sourceX, sourceY, Math.max(1, right - sourceX), Math.max(1, bottom - sourceY));
    }

    private Color parseGridColor(String value) {
        if (value == null) {
            throw new IllegalArgumentException("격자 색상이 필요합니다.");
        }
        String color = value.trim();
        try {
            if (color.matches("#[0-9a-fA-F]{8}")) {
                int rgba = Integer.parseUnsignedInt(color.substring(1), 16);
                return new Color(Integer.rotateRight(rgba, 8), true);
            }
            boolean hasAlpha = color.startsWith("rgba(");
            if ((hasAlpha || color.startsWith("rgb(")) && color.endsWith(")")) {
                String[] channels = color.substring(color.indexOf('(') + 1, color.length() - 1).split(",", -1);
                if (channels.length != (hasAlpha ? 4 : 3)) {
                    throw new IllegalArgumentException();
                }
                float red = Float.parseFloat(channels[0]) / 255;
                float green = Float.parseFloat(channels[1]) / 255;
                float blue = Float.parseFloat(channels[2]) / 255;
                float alpha = hasAlpha ? Float.parseFloat(channels[3]) : 1;
                if (!Float.isFinite(red) || !Float.isFinite(green) || !Float.isFinite(blue) || !Float.isFinite(alpha)) {
                    throw new IllegalArgumentException();
                }
                return new Color(red, green, blue, alpha);
            }
            return Color.decode(color);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("격자 색상 형식이 올바르지 않습니다.", error);
        }
    }

    private void drawGrid(BufferedImage image, PageCalculationService.Page page, double gridSize, Settings settings, Color gridColor) {
        Graphics2D graphics = image.createGraphics();
        try {
            double width = page.sourceWidth();
            double height = page.sourceHeight();
            graphics.scale(image.getWidth() / width, image.getHeight() / height);
            graphics.setColor(gridColor);
            graphics.setStroke(new BasicStroke((float) (settings.gridPenSize() / (settings.scale() * 0.01))));

            for (double column = 0; column * gridSize <= width + 8 * Math.ulp(width); column++) {
                double x = column * gridSize;
                graphics.draw(new Line2D.Double(x, 0, x, height));
            }
            for (double row = 0; row * gridSize <= height + 8 * Math.ulp(height); row++) {
                double y = row * gridSize;
                graphics.draw(new Line2D.Double(0, y, width, y));
            }
        } finally {
            graphics.dispose();
        }
    }

    private byte[] toPng(BufferedImage image) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private double toMm(double value, boolean isPx) {
        return isPx ? value * 25.4 / DEFAULT_DPI : value;
    }

    private double toPx(double value, boolean isPx) {
        return isPx ? value : value * DEFAULT_DPI / 25.4;
    }

    public record Request(
            double imageWidth,
            double imageHeight,
            Settings settings
    ) {
    }

    public record Settings(
            boolean isPx,
            double marginTop,
            double marginBottom,
            double marginLeft,
            double marginRight,
            double paperWidth,
            double paperHeight,
            boolean isGrid,
            double gridSize,
            String gridPenColor,
            double gridPenSize,
            double scale
    ) {
    }

    public record Result(String pdfBase64, String previewBase64) {
    }
}
