import React, { useEffect, useRef, useState } from "react";
import { ImagePlus, Trash2, Upload } from "lucide-react";
import { toast } from "sonner";
import { cn } from "../../lib/utils";
import { resolveMediaUrl } from "../../utils/mediaUrl";
import { Button } from "../ui/button";

const MAX_IMAGE_SIZE_BYTES = 5 * 1024 * 1024; // 5MB
const ALLOWED_MIME_TYPES = new Set(["image/png", "image/jpeg", "image/jpg", "image/webp"]);
const ALLOWED_EXTENSIONS = /\.(png|jpe?g|webp)$/i;

interface ImagePickerFieldProps {
    label?: string;
    currentUrl?: string | null;
    selectedFile: File | null;
    onFileChange: (file: File | null) => void;
    onClearExisting?: () => void;
    shape?: "circle" | "rounded";
    disabled?: boolean;
    helperText?: string;
}

export const ImagePickerField: React.FC<ImagePickerFieldProps> = ({
    label = "Ảnh đại diện",
    currentUrl,
    selectedFile,
    onFileChange,
    onClearExisting,
    shape = "circle",
    disabled = false,
    helperText = "Hỗ trợ PNG, JPG, WEBP (tối đa 5MB)."
}) => {
    const fileInputRef = useRef<HTMLInputElement | null>(null);
    const [objectUrl, setObjectUrl] = useState<string | null>(null);
    const [validationError, setValidationError] = useState<string | null>(null);

    useEffect(() => {
        if (!selectedFile) {
            setObjectUrl(null);
            return;
        }
        const url = URL.createObjectURL(selectedFile);
        setObjectUrl(url);
        return () => {
            URL.revokeObjectURL(url);
        };
    }, [selectedFile]);

    const previewUrl = objectUrl ?? resolveMediaUrl(currentUrl);
    const hasImage = Boolean(previewUrl);

    const handleInputChange = (event: React.ChangeEvent<HTMLInputElement>) => {
        const file = event.target.files?.[0];
        event.target.value = "";
        if (!file) {
            return;
        }

        const mimeValid = file.type ? ALLOWED_MIME_TYPES.has(file.type.toLowerCase()) : false;
        const extValid = ALLOWED_EXTENSIONS.test(file.name);
        if (!mimeValid && !extValid) {
            const msg = "Định dạng ảnh không hợp lệ. Vui lòng chọn tệp PNG, JPG hoặc WEBP.";
            setValidationError(msg);
            toast.error(msg);
            return;
        }
        if (file.type && !ALLOWED_MIME_TYPES.has(file.type.toLowerCase())) {
            const msg = "Định dạng ảnh không hợp lệ. Vui lòng chọn tệp PNG, JPG hoặc WEBP.";
            setValidationError(msg);
            toast.error(msg);
            return;
        }
        if (file.size <= 0) {
            const msg = "Tệp ảnh được chọn bị rỗng. Vui lòng chọn tệp khác.";
            setValidationError(msg);
            toast.error(msg);
            return;
        }
        if (file.size > MAX_IMAGE_SIZE_BYTES) {
            const msg = "Dung lượng ảnh vượt quá giới hạn cho phép (tối đa 5MB).";
            setValidationError(msg);
            toast.error(msg);
            return;
        }

        setValidationError(null);
        onFileChange(file);
    };

    const handleRemove = () => {
        setValidationError(null);
        if (selectedFile) {
            onFileChange(null);
        }
        onClearExisting?.();
    };

    return (
        <div className="space-y-2">
            {label && <span className="block text-xs font-semibold text-slate-700">{label}</span>}
            <div className="flex items-center gap-3.5 rounded-xl border border-border bg-slate-50/70 p-3">
                <div
                    className={cn(
                        "flex h-16 w-16 shrink-0 items-center justify-center overflow-hidden border border-slate-200 bg-white text-slate-400",
                        shape === "circle" ? "rounded-full" : "rounded-xl"
                    )}
                >
                    {previewUrl ? (
                        <img
                            src={previewUrl}
                            alt="Xem trước ảnh"
                            className="h-full w-full object-cover"
                        />
                    ) : (
                        <ImagePlus className="h-6 w-6" />
                    )}
                </div>

                <div className="min-w-0 flex-1 space-y-1.5">
                    <input
                        ref={fileInputRef}
                        type="file"
                        accept="image/png,image/jpeg,image/webp"
                        onChange={handleInputChange}
                        disabled={disabled}
                        className="hidden"
                    />

                    <div className="flex flex-wrap items-center gap-2">
                        <Button
                            type="button"
                            size="sm"
                            variant="outline"
                            disabled={disabled}
                            onClick={() => fileInputRef.current?.click()}
                            className="h-8 text-xs gap-1.5"
                        >
                            <Upload className="h-3.5 w-3.5 shrink-0" />
                            <span>{hasImage ? "Chọn ảnh khác" : "Chọn ảnh từ máy tính"}</span>
                        </Button>

                        {hasImage && (
                            <Button
                                type="button"
                                size="sm"
                                variant="ghost"
                                disabled={disabled}
                                onClick={handleRemove}
                                className="h-8 px-2.5 text-xs text-rose-600 hover:bg-rose-50 hover:text-rose-700 gap-1"
                            >
                                <Trash2 className="h-3.5 w-3.5 shrink-0" />
                                <span>Xóa ảnh</span>
                            </Button>
                        )}
                    </div>

                    <p className="truncate text-[11px] text-muted-foreground">
                        {selectedFile ? `Đã chọn: ${selectedFile.name}` : helperText}
                    </p>
                </div>
            </div>

            {validationError && (
                <p className="text-xs text-rose-600">{validationError}</p>
            )}
        </div>
    );
};

export default ImagePickerField;
