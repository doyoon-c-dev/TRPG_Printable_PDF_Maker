package com.trpg_printable_pdf_maker.trpg_printable_pdf_maker.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class PageCalculationService {

    public List<Page> calculate(Request request) {
        if (!isPositiveFinite(request.imageWidth())
                || !isPositiveFinite(request.imageHeight())
                || !isPositiveFinite(request.printableWidth())
                || !isPositiveFinite(request.printableHeight())
                || (request.isGrid() && !isPositiveFinite(request.gridSize()))) {
            return List.of();
        }

        double pageWidth = request.printableWidth();
        double pageHeight = request.printableHeight();

        if (request.isGrid()) {
            pageWidth = Math.floor(snapNearInteger(pageWidth / request.gridSize())) * request.gridSize();
            pageHeight = Math.floor(snapNearInteger(pageHeight / request.gridSize())) * request.gridSize();
            if (!isPositiveFinite(pageWidth) || !isPositiveFinite(pageHeight)) {
                return List.of();
            }
        }

        double columns = Math.max(1, Math.ceil(snapNearInteger(request.imageWidth() / pageWidth)));
        double rows = Math.max(1, Math.ceil(snapNearInteger(request.imageHeight() / pageHeight)));
        if (columns * rows > Integer.MAX_VALUE) {
            return List.of();
        }
        int pagesX = (int) columns;
        int pagesY = (int) rows;
        List<Page> pages = new ArrayList<>(pagesX * pagesY);
        int pageIndex = 0;

        for (int y = 0; y < pagesY; y++) {
            for (int x = 0; x < pagesX; x++) {
                double sourceX = x * pageWidth;
                double sourceY = y * pageHeight;
                double sourceRight = x == pagesX - 1 ? request.imageWidth() : (x + 1) * pageWidth;
                double sourceBottom = y == pagesY - 1 ? request.imageHeight() : (y + 1) * pageHeight;

                pages.add(new Page(pageIndex++, sourceX, sourceY, sourceRight - sourceX, sourceBottom - sourceY));
            }
        }

        return pages;
    }

    private static boolean isPositiveFinite(double value) {
        return Double.isFinite(value) && value > 0;
    }

    private static double snapNearInteger(double value) {
        double nearest = Math.rint(value);
        // Allow for floating-point error from unit conversion and scaling at exact boundaries.
        return Math.abs(value - nearest) <= 8 * Math.ulp(nearest) ? nearest : value;
    }

    public record Request(
            double imageWidth,
            double imageHeight,
            double gridSize,
            double printableWidth,
            double printableHeight,
            boolean isGrid
    ) {
    }

    public record Page(
            int pageIndex,
            double sourceX,
            double sourceY,
            double sourceWidth,
            double sourceHeight
    ) {
    }
}
