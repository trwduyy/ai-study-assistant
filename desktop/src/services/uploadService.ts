import apiClient from "./apiClient";
import { ApiResponse } from "../types";

export interface ImageUploadResponse {
    url: string;
    fileName: string;
    mimeType: string;
    sizeBytes: number;
}

export const uploadService = {
    async uploadImage(file: File): Promise<ImageUploadResponse> {
        const formData = new FormData();
        formData.append("file", file);
        const response = await apiClient.post<ApiResponse<ImageUploadResponse>>(
            "/uploads/image",
            formData
        );
        return response.data.data;
    }
};

export default uploadService;
