export interface SplitPagesOptions {
    imageWidth: number;
    imageHeight: number;

    gridSize: number;

    printableWidth: number;
    printableHeight: number;

    isGrid: boolean;
}

export interface SplitPages {
    pageIndex: number;

    sourceX: number;
    sourceY: number;

    sourceWidth: number;
    sourceHeight: number;
}

function snapNearInteger(value: number): number {
    const nearest = Math.round(value);
    const tolerance = 8 * Number.EPSILON * nearest;
    return Math.abs(value - nearest) <= tolerance ? nearest : value;
}

export function splitPages({
    imageWidth,
    imageHeight,
    gridSize,
    printableWidth,
    printableHeight,
    isGrid
}: SplitPagesOptions): SplitPages[] {

    const dimensions = [imageWidth, imageHeight, printableWidth, printableHeight];
    if (isGrid) dimensions.push(gridSize);
    if (dimensions.some(value => !Number.isFinite(value) || value <= 0)) {
        return [];
    }



    let pageWidth: number;
    let pageHeight: number;

    if (isGrid) {
        //한 페이지에 들어갈 grid cell 수
        const cellsPerPageX = Math.floor(snapNearInteger(printableWidth / gridSize));
        const cellsPerPageY = Math.floor(snapNearInteger(printableHeight / gridSize));

        if (cellsPerPageX <= 0 || cellsPerPageY <= 0) return [];

        //실제 한 페이지가 차지하는 이미지 영역
        //반드시 grid의 배수
        pageWidth = cellsPerPageX * gridSize;
        pageHeight = cellsPerPageY * gridSize;

    }
    else {
        //그리드가 없을 때는 그냥 printable 영역을 한 페이지로 사용
        pageWidth = printableWidth;
        pageHeight = printableHeight;

    }


    const pagesX = Math.max(1, Math.ceil(snapNearInteger(imageWidth / pageWidth)));
    const pagesY = Math.max(1, Math.ceil(snapNearInteger(imageHeight / pageHeight)));
    if (!Number.isFinite(pageWidth) || !Number.isFinite(pageHeight) || pagesX * pagesY > 2_147_483_647) {
        return [];
    }
    const pages: SplitPages[] = [];

    let pageIndex = 0;

    for (let y = 0; y < pagesY; y++) {
        for (let x = 0; x < pagesX; x++) {

            const sourceX = x * pageWidth;
            const sourceY = y * pageHeight;


            //이미지의 크기가 페이지보다 클 경우를 대비
            const sourceRight = x === pagesX - 1 ? imageWidth : (x + 1) * pageWidth;
            const sourceBottom = y === pagesY - 1 ? imageHeight : (y + 1) * pageHeight;
            const sourceWidth = sourceRight - sourceX;
            const sourceHeight = sourceBottom - sourceY;

            pages.push({ pageIndex, sourceX, sourceY, sourceWidth, sourceHeight });

            pageIndex++;
        }
    }

    return pages;
}
