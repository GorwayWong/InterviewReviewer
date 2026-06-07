package com.gorway.interreview.storage;

import com.gorway.interreview.storage.StorageDtos.UploadImageResponse;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface StorageService {

    UploadImageResponse uploadImage(UUID userId, MultipartFile file);
}
