package com.gorway.interreview.storage;

/**
 * 素材接口响应模型。
 */
public final class StorageDtos {

    private StorageDtos() {
    }

    /**
     * 图片上传后的访问信息和对象元数据。
     */
    public record UploadImageResponse(String url, String objectKey, String mimeType, long sizeBytes) {
    }
}
