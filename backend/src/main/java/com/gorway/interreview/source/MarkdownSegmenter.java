package com.gorway.interreview.source;

import com.gorway.interreview.auth.Hashing;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MarkdownSegmenter {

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

    public record Segment(int index, String headingPath, String rawMd, String plainText, String exactHash) {
    }
}
