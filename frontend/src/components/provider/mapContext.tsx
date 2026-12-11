import { CanvasContext } from "@/components/context/canvasContext";
import { ImageContext } from "@/components/context/imageContext";
import { PdfContext, type GeneratedPdf } from "@/components/context/pdfContext";
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { type CanvasSettings } from "@/components/context/canvasContext";
import { type ImageData } from "@/components/utils/fileToImage";
import type { SplitPages } from "../utils/canvas/splitPages";
import { makePdf } from "../utils/canvas/makePdf";
import { toaster } from "../ui/toaster";

function downloadPdfBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}

export function MapContextProvider({ children }: { children: ReactNode }) {

  //현재 viewport에 보이고 있는 선택된 이미지의 데이터
  //id: string, file:File, image:HTMLImageElement
  const [selectedImage, setSelectedImage] = useState<ImageData | null>(null);

  //현재 업로드된 이미지들의 이미지데이터 배열
  const [uploadedImages, setUploadedImages] = useState<ImageData[]>([]);

  const [canvasSettings, setCanvasSettings] = useState<CanvasSettings>({
    isPx: true,

    marginTop: 100,
    marginBottom: 100,
    marginLeft: 100,
    marginRight: 100,

    paperWidth: 2480,
    paperHeight: 3508,

    isGrid: true,
    gridSize: 300,
    gridPenColor: "#000000",
    gridPenSize: 10,

    scale: 100,

  })

  //한 페이지 당 이미지를 가져올 좌상단 점 좌표와 너비, 높이가 저장되어 있음
  const [pages, setPages] = useState<SplitPages[]>([]);

  //마우스로 드래그 입력받아 gridSize를 정할 때 마우스이벤트 모드인지 여부
  const [isResizingGrid, setIsResizingGrid] = useState(false);

  //생성된 pdf들의 배열
  //id:string, name:string, blob:Blob, previewUrl:string, createdAt: number
  const [generatedPdfs, setGeneratedPdfs] = useState<GeneratedPdf[]>([]);

  //deletePdf나 useCallback에서 오래된 state 사용하지 않도록 ref 생성
  const generatedPdfsRef = useRef(generatedPdfs);
  const uploadedImagesRef = useRef(uploadedImages);
  useEffect(() => {
    generatedPdfsRef.current = generatedPdfs;
  }, [generatedPdfs]);
  useEffect(() => {
    uploadedImagesRef.current = uploadedImages;
  }, [uploadedImages]);

  //true : pdf생성 혹은 merge download 중
  const [isLoading, setIsLoading] = useState(false);
  //pdf 생성 중 혹은 merge download 중
  const [loadingMessage, setLoadingMessage] = useState("");

  //현재 선택된 이미지를 pdf로 변환한 뒤 pdfList에 추가
  const addPdf = useCallback(async () => {
    if (!selectedImage) return;

    //로딩 시작
    setIsLoading(true);
    setLoadingMessage("Creating PDF...");

    try {
      //상태 변경 직후 로딩 UI를 그릴 시간을 줌
      await new Promise<void>((resolve) => setTimeout(resolve, 0));

      const result = await makePdf({
        file: selectedImage.file,
        imageWidth: selectedImage.image.naturalWidth,
        imageHeight: selectedImage.image.naturalHeight,
        option: canvasSettings,
      });

      if (!result) return;

      setGeneratedPdfs(prev => [...prev, {
        id: crypto.randomUUID(),
        name: `split_${selectedImage.file.name}.pdf`, //file name
        blob: result.blob,                            //pdf
        previewUrl: result.previewUrl,                //preview 이미지
        createdAt: Date.now(),
      }]);
    } catch (error) {
      const message = error instanceof Error ? error.message : "Please check the image and PDF settings.";
      toaster.create({
        title: "PDF creation failed",
        description: message,
        type: "error",
        duration: 5000,
      });
    } finally {
      //로딩 종료
      setIsLoading(false);
      setLoadingMessage("");
    }
  }, [canvasSettings, selectedImage]);

  //pdf리스트에서 pdf 삭제
  //useCallback -> 최초 생성 후 재사용
  const deletePdf = useCallback((id: string) => {
    //id로 삭제할 pdf 식별
    const target = generatedPdfsRef.current.find(pdf => pdf.id === id);

    //미리보기 Url 브라우저 메모리에서 해제
    if (target?.previewUrl.startsWith("blob:")) {
      URL.revokeObjectURL(target.previewUrl);
    }

    //새 배열 저장
    setGeneratedPdfs(prev => prev.filter(pdf => pdf.id !== id));
  }, []);

  //pdf 개별 저장 버튼 클릭시 실행
  const downloadPdf = useCallback((id: string) => {
    //id로 다운로드할 pdf 식별
    const pdf = generatedPdfs.find(item => item.id === id);
    //pdf가 존재하지 않을 시 종료
    if (!pdf) return;

    downloadPdfBlob(pdf.blob, pdf.name);
  }, [generatedPdfs]);

  const mergePdfs = useCallback(async () => {
    if (generatedPdfs.length < 2 || isLoading) return;

    setIsLoading(true);
    setLoadingMessage("Downloading PDF...");

    try {
      const formData = new FormData();
      for (const pdf of generatedPdfs) {
        formData.append("files", pdf.blob, pdf.name);
      }

      const response = await fetch("/api/pdfs/merge", { method: "POST", body: formData });
      if (!response.ok) {
        const problem = await response.json().catch(() => null);
        const message = response.status === 413
          ? "The selected PDFs exceed the upload size limit."
          : "The server could not merge the selected PDFs.";
        throw new Error(typeof problem?.detail === "string" ? problem.detail : message);
      }

      downloadPdfBlob(await response.blob(), "merged-maps.pdf");
    } catch (error) {
      toaster.create({
        title: "PDF merge failed",
        description: error instanceof Error ? error.message : "Please try again.",
        type: "error",
        duration: 5000,
      });
    } finally {
      setIsLoading(false);
      setLoadingMessage("");
    }
  }, [generatedPdfs, isLoading]);

  //메모리 누수 방지
  //언마운트 될 때 임시 url 전부 삭제
  useEffect(() => {
    return () => {
      generatedPdfsRef.current.forEach((pdf) => {
        if (pdf.previewUrl.startsWith("blob:")) {
          URL.revokeObjectURL(pdf.previewUrl);
        }
      });
      uploadedImagesRef.current.forEach((image) => URL.revokeObjectURL(image.objectUrl));
    };
  }, []);

  //useMemo 사용하여 값이 변경되었을 때만 실행
  const imageContextValue = useMemo(() => ({
    selectedImage,
    setSelectedImage,
    uploadedImages,
    setUploadedImages,
  }), [selectedImage, uploadedImages]);

  const canvasContextValue = useMemo(() => ({
    canvasSettings,
    pages,
    setPages,
    setCanvasSettings,
    isResizingGrid,
    setIsResizingGrid,
  }), [canvasSettings, isResizingGrid, pages]);

  const pdfContextValue = useMemo(() => ({
    generatedPdfs,
    addPdf,
    deletePdf,
    downloadPdf,
    mergePdfs,
    isLoading,
    loadingMessage,
  }), [addPdf, deletePdf, downloadPdf, generatedPdfs, isLoading, loadingMessage, mergePdfs]);

  return (
    <ImageContext.Provider value={imageContextValue}>
      <CanvasContext.Provider value={canvasContextValue}>
        <PdfContext.Provider value={pdfContextValue}>
          {children}
        </PdfContext.Provider>
      </CanvasContext.Provider>
    </ImageContext.Provider>
  );
}