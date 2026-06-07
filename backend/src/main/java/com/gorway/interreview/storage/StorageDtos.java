package com.gorway.interreview.storage;

public final class StorageDtos {

    private StorageDtos() {
    }

    public record UploadImageResponse(String url, String objectKey, String mimeType, long sizeBytes) {
    }
}
