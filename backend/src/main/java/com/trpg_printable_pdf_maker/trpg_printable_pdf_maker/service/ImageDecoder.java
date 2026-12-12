package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service;

import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ImageDecoder {
    private static final int EXIF_ORIENTATION = 0x0112;

    private ImageDecoder() {
    }

    static BufferedImage read(MultipartFile file) throws IOException {
        try (InputStream input = file.getInputStream();
             ImageInputStream stream = ImageIO.createImageInputStream(input)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("지원하지 않는 이미지입니다.");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                int orientation = "JPEG".equalsIgnoreCase(reader.getFormatName()) ? jpegOrientation(reader) : 1;
                return orient(reader.read(0), orientation);
            } finally {
                reader.dispose();
            }
        }
    }

    private static int jpegOrientation(ImageReader reader) throws IOException {
        Node metadata = reader.getImageMetadata(0).getAsTree("javax_imageio_jpeg_image_1.0");
        for (Node child = metadata.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!"markerSequence".equals(child.getNodeName())) continue;
            for (Node marker = child.getFirstChild(); marker != null; marker = marker.getNextSibling()) {
                if (marker instanceof IIOMetadataNode node && "unknown".equals(node.getNodeName())
                        && "225".equals(node.getAttribute("MarkerTag")) && node.getUserObject() instanceof byte[] data) {
                    int orientation = exifOrientation(data);
                    if (orientation != 1) return orientation;
                }
            }
        }
        return 1;
    }

    private static int exifOrientation(byte[] data) {
        if (data.length < 14 || data[0] != 'E' || data[1] != 'x' || data[2] != 'i'
                || data[3] != 'f' || data[4] != 0 || data[5] != 0) {
            return 1;
        }

        ByteBuffer tiff = ByteBuffer.wrap(data, 6, data.length - 6).slice();
        switch (tiff.getShort(0)) {
            case 0x4949 -> tiff.order(ByteOrder.LITTLE_ENDIAN);
            case 0x4d4d -> tiff.order(ByteOrder.BIG_ENDIAN);
            default -> { return 1; }
        }
        if (tiff.getShort(2) != 42) return 1;

        int directory = tiff.getInt(4);
        if (directory < 8 || directory > tiff.limit() - 2) return 1;
        int entryCount = Short.toUnsignedInt(tiff.getShort(directory));
        int start = directory + 2;
        if (entryCount > (tiff.limit() - start) / 12) return 1;

        for (int index = 0; index < entryCount; index++) {
            int entry = start + index * 12;
            if (tiff.getShort(entry) == EXIF_ORIENTATION && tiff.getShort(entry + 2) == 3
                    && tiff.getInt(entry + 4) == 1) {
                int orientation = tiff.getShort(entry + 8);
                return orientation >= 1 && orientation <= 8 ? orientation : 1;
            }
        }
        return 1;
    }

    private static BufferedImage orient(BufferedImage image, int orientation) {
        if (orientation == 1) return image;

        int width = image.getWidth();
        int height = image.getHeight();
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
            default -> throw new IllegalArgumentException("Invalid EXIF orientation");
        };
        boolean swapsAxes = orientation >= 5;
        BufferedImage oriented = new BufferedImage(
                swapsAxes ? height : width, swapsAxes ? width : height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = oriented.createGraphics();
        try {
            graphics.drawImage(image, transform, null);
        } finally {
            graphics.dispose();
        }
        return oriented;
    }
}
