package com.gorway.interreview.storage;

import com.gorway.interreview.storage.StorageDtos.UploadImageResponse;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

/**
 * 素材存储服务接口。
 *
 * <p>目前只有阿里云 OSS 实现，抽象接口方便未来替换本地存储或其他云厂商。</p>
 */
public interface StorageService {

    /**
     * 上传图片并返回公开访问信息。
     */
    UploadImageResponse uploadImage(UUID userId, MultipartFile file);
}
