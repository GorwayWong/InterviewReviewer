package com.gorway.interreview.storage;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.credentials.StaticCredentialsProvider;
import com.aliyun.sdk.service.oss2.models.PutObjectRequest;
import com.aliyun.sdk.service.oss2.transport.BinaryData;
import com.gorway.interreview.auth.Hashing;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.config.AppProperties;
import com.gorway.interreview.source.SourceAsset;
import com.gorway.interreview.source.SourceAssetRepository;
import com.gorway.interreview.storage.StorageDtos.UploadImageResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AliyunOssStorageService implements StorageService {

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
        "image/jpeg",
        "image/png",
        "image/gif",
        "image/webp"
    );

    private final AppProperties appProperties;
    private final ObjectKeyGenerator objectKeyGenerator;
    private final SourceAssetRepository sourceAssetRepository;

    public AliyunOssStorageService(
        AppProperties appProperties,
        ObjectKeyGenerator objectKeyGenerator,
        SourceAssetRepository sourceAssetRepository
    ) {
        this.appProperties = appProperties;
        this.objectKeyGenerator = objectKeyGenerator;
        this.sourceAssetRepository = sourceAssetRepository;
    }

    @Override
    @Transactional
    public UploadImageResponse uploadImage(UUID userId, MultipartFile file) {
        validate(file);
        if (!appProperties.getStorage().isConfigured()) {
            throw ApiException.badRequest("Aliyun OSS is not configured");
        }
        String objectKey = objectKeyGenerator.imageKey(userId, file.getOriginalFilename());
        byte[] bytes;
        try {
            bytes = file.getBytes();
            upload(objectKey, bytes);
        } catch (IOException exception) {
            throw ApiException.badRequest("Cannot read uploaded image");
        }
        String publicUrl = publicUrl(objectKey);
        SourceAsset asset = new SourceAsset();
        asset.setUserId(userId);
        asset.setObjectKey(objectKey);
        asset.setPublicUrl(publicUrl);
        asset.setMimeType(file.getContentType());
        asset.setSizeBytes(file.getSize());
        asset.setChecksum(Hashing.sha256(bytes));
        sourceAssetRepository.save(asset);
        return new UploadImageResponse(publicUrl, objectKey, file.getContentType(), file.getSize());
    }

    private void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Image file is required");
        }
        if (file.getSize() > 8 * 1024 * 1024) {
            throw ApiException.badRequest("Image file must be <= 8MB");
        }
        if (file.getContentType() == null || !ALLOWED_MIME_TYPES.contains(file.getContentType())) {
            throw ApiException.badRequest("Unsupported image content type");
        }
    }

    private void upload(String objectKey, byte[] bytes) {
        AppProperties.Storage storage = appProperties.getStorage();
        var builder = OSSClient.newBuilder()
            .credentialsProvider(new StaticCredentialsProvider(storage.getAccessKeyId(), storage.getAccessKeySecret()))
            .region(storage.getRegion());
        if (storage.getEndpoint() != null && !storage.getEndpoint().isBlank()) {
            builder.endpoint(storage.getEndpoint());
        }
        try (OSSClient client = builder.build()) {
            client.putObject(PutObjectRequest.newBuilder()
                .bucket(storage.getBucket())
                .key(objectKey)
                .body(BinaryData.fromBytes(bytes))
                .build());
        } catch (Exception exception) {
            throw ApiException.badRequest("Aliyun OSS upload failed: " + exception.getMessage());
        }
    }

    private String publicUrl(String objectKey) {
        AppProperties.Storage storage = appProperties.getStorage();
        if (storage.getPublicBaseUrl() != null && !storage.getPublicBaseUrl().isBlank()) {
            return stripTrailingSlash(storage.getPublicBaseUrl()) + "/" + objectKey;
        }
        String endpoint = storage.getEndpoint();
        if (endpoint == null || endpoint.isBlank()) {
            endpoint = "https://oss-" + storage.getRegion() + ".aliyuncs.com";
        }
        return stripTrailingSlash(endpoint).replace("://", "://" + storage.getBucket() + ".") + "/" + objectKey;
    }

    private String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
