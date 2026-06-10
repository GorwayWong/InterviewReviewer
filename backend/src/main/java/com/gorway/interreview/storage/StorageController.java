package com.gorway.interreview.storage;

import com.gorway.interreview.auth.SecurityUtils;
import com.gorway.interreview.common.Result;
import com.gorway.interreview.storage.StorageDtos.UploadImageResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 素材上传接口。
 */
@RestController
@RequestMapping("/api/assets")
public class StorageController {

    private final StorageService storageService;

    public StorageController(StorageService storageService) {
        this.storageService = storageService;
    }

    /**
     * 上传图片素材，返回可写入 Markdown 的公开地址。
     */
    @PostMapping("/images")
    public Result<UploadImageResponse> uploadImage(@RequestParam("file") MultipartFile file) {
        return Result.ok(storageService.uploadImage(SecurityUtils.currentUserId(), file));
    }
}
