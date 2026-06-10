package com.gorway.interreview.source;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 上传素材仓库。
 */
public interface SourceAssetRepository extends JpaRepository<SourceAsset, UUID> {
}
