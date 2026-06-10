package com.gorway.interreview.source;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * 导入文档切分后的片段。
 *
 * <p>片段是 AI 抽题的最小处理单元。保存片段可以让后续排查“某道题为什么被抽出来”
 * 时追溯到原始 Markdown。</p>
 */
@Entity
@Table(name = "source_segment")
public class SourceSegment {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "segment_index", nullable = false)
    private int segmentIndex;

    @Column(name = "heading_path")
    private String headingPath;

    @Column(name = "raw_md", nullable = false, columnDefinition = "text")
    private String rawMd;

    @Column(name = "plain_text", nullable = false, columnDefinition = "text")
    private String plainText;

    @Column(name = "image_refs_json")
    private String imageRefsJson = "[]";

    @Column(name = "formula_refs_json")
    private String formulaRefsJson = "[]";

    @Column(name = "llm_status", nullable = false)
    private String llmStatus = "PENDING";

    @Column(name = "exact_hash", nullable = false)
    private String exactHash;

    public UUID getId() {
        return id;
    }

    public void setDocumentId(UUID documentId) {
        this.documentId = documentId;
    }

    public void setSegmentIndex(int segmentIndex) {
        this.segmentIndex = segmentIndex;
    }

    public void setHeadingPath(String headingPath) {
        this.headingPath = headingPath;
    }

    public String getRawMd() {
        return rawMd;
    }

    public void setRawMd(String rawMd) {
        this.rawMd = rawMd;
    }

    public void setPlainText(String plainText) {
        this.plainText = plainText;
    }

    public void setLlmStatus(String llmStatus) {
        this.llmStatus = llmStatus;
    }

    public void setExactHash(String exactHash) {
        this.exactHash = exactHash;
    }
}
