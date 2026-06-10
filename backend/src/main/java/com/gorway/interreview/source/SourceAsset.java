package com.gorway.interreview.source;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 用户上传的资料素材。
 *
 * <p>当前主要记录图片在 OSS 中的 objectKey、公开 URL、MIME、大小和校验和。
 * documentId 允许为空，表示素材可以先上传，再由 Markdown 文档引用或后续绑定。</p>
 */
@Entity
@Table(name = "source_asset")
public class SourceAsset {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "document_id")
    private UUID documentId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "object_key", nullable = false)
    private String objectKey;

    @Column(name = "public_url", nullable = false)
    private String publicUrl;

    @Column(name = "mime_type", nullable = false)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column
    private String checksum;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        createdAt = Instant.now();
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public void setPublicUrl(String publicUrl) {
        this.publicUrl = publicUrl;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public void setChecksum(String checksum) {
        this.checksum = checksum;
    }
}
