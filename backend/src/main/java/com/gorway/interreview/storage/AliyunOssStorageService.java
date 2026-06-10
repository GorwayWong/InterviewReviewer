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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 阿里云 OSS 图片存储实现。
 *
 * <p>上传成功后会把 OSS objectKey、公开访问地址、文件类型、大小和校验和写入
 * {@link SourceAsset}，供资料 Markdown 引用和后续追踪。</p>
 */
@Service
public class AliyunOssStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(AliyunOssStorageService.class);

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

    /**
     * 上传当前用户的一张图片。
     *
     * <p>业务上只允许常见图片 MIME 类型，且最大 8MB。返回的 url 可以直接插入 Markdown。</p>
     */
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

    /**
     * 校验上传图片的基础约束。
     */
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

    /**
     * 调用 OSS SDK 写入对象。
     */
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
            log.error("Aliyun OSS upload failed for key: {}", objectKey, exception);
            throw ApiException.badRequest("Image upload failed, please try again");
        }
    }

    /**
     * 生成前端可访问的公开 URL。
     *
     * <p>如果配置了 CDN/自定义域名 publicBaseUrl，就优先使用；否则按 OSS endpoint
     * 和 bucket 拼出默认访问地址。</p>
     */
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
