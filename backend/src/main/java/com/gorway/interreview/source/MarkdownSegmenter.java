package com.gorway.interreview.source;

import com.gorway.interreview.auth.Hashing;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Markdown 资料切片器。
 *
 * <p>导入流程按一级到三级标题切分文档，尽量让每次 AI 抽题都处理一个相对完整的知识片段。
 * 切片同时生成纯文本和 hash，分别用于检索展示和来源追溯。</p>
 */
@Component
public class MarkdownSegmenter {

    /**
     * 按 Markdown 标题切分资料。
     *
     * <p>遇到新的 1-3 级标题时结束上一段；如果文档没有标题，则整篇作为一个片段处理。</p>
     */
    public List<Segment> segment(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return List.of();
        }
        List<Segment> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String currentHeading = "";
        int index = 0;
        for (String line : markdown.split("\\R")) {
            if (line.matches("^#{1,3}\\s+.*") && !current.isEmpty()) {
                segments.add(toSegment(index++, currentHeading, current.toString()));
                current.setLength(0);
                currentHeading = line.replaceFirst("^#{1,6}\\s+", "").trim();
            } else if (line.matches("^#{1,3}\\s+.*")) {
                currentHeading = line.replaceFirst("^#{1,6}\\s+", "").trim();
            }
            current.append(line).append('\n');
        }
        if (!current.isEmpty()) {
            segments.add(toSegment(index, currentHeading, current.toString()));
        }
        return segments;
    }

    /**
     * 生成片段对象。
     *
     * <p>plainText 会移除代码块、图片、链接和常见 Markdown 标记，仅用于粗略文本展示；
     * rawMd 保留原始内容，真正抽题仍使用它。</p>
     */
    private Segment toSegment(int index, String heading, String rawMd) {
        String plain = rawMd
            .replaceAll("(?s)```.*?```", " ")
            .replaceAll("!\\[[^]]*]\\([^)]*\\)", " ")
            .replaceAll("\\[[^]]*]\\([^)]*\\)", " ")
            .replaceAll("[#*_`>\\-]", " ")
            .replaceAll("\\s+", " ")
            .trim();
        return new Segment(index, heading, rawMd.trim(), plain, Hashing.sha256(rawMd.trim()));
    }

    /**
     * 单个资料片段。
     *
     * @param index 文档内的顺序号
     * @param headingPath 当前片段所属标题
     * @param rawMd 保留 Markdown 语义的原文
     * @param plainText 去除主要 Markdown 标记后的纯文本
     * @param exactHash 片段原文 hash，用于追溯和未来增量导入
     */
    public record Segment(int index, String headingPath, String rawMd, String plainText, String exactHash) {
    }
}
