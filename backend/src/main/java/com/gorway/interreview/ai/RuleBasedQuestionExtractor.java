package com.gorway.interreview.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * 不依赖外部模型的兜底抽题器。
 *
 * <p>它识别常见的 Q/A、问题/答案、题目/解析格式；如果没有明确格式，
 * 会把整个片段当作一道需要补答案的题。这样即使没有 AI 配置，导入也能产生可编辑题卡。</p>
 */
@Component
public class RuleBasedQuestionExtractor {

    /**
     * 从 Markdown 中抽取题卡。
     */
    public List<QuestionCard> extract(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return List.of();
        }
        List<QuestionCard> qa = extractLineBased(markdown);
        if (!qa.isEmpty()) {
            return qa;
        }
        return List.of(new QuestionCard(trimQuestion(markdown), "", inferTopics(markdown), "unknown", true).normalized());
    }

    /**
     * 按行识别题目和答案边界。
     *
     * <p>遇到新的题目前，会把上一组 stem/answer 收束成一张卡。</p>
     */
    private List<QuestionCard> extractLineBased(String markdown) {
        List<QuestionCard> cards = new ArrayList<>();
        StringBuilder stem = new StringBuilder();
        StringBuilder answer = new StringBuilder();
        boolean readingAnswer = false;

        for (String line : markdown.split("\\R")) {
            String trimmed = line.trim();
            if (startsQuestion(trimmed)) {
                if (!stem.isEmpty()) {
                    cards.add(toCard(stem.toString(), answer.toString(), markdown));
                    stem.setLength(0);
                    answer.setLength(0);
                }
                readingAnswer = false;
                stem.append(stripPrefix(trimmed)).append('\n');
            } else if (startsAnswer(trimmed)) {
                readingAnswer = true;
                answer.append(stripPrefix(trimmed)).append('\n');
            } else if (readingAnswer) {
                answer.append(line).append('\n');
            } else {
                stem.append(line).append('\n');
            }
        }
        if (!stem.isEmpty()) {
            cards.add(toCard(stem.toString(), answer.toString(), markdown));
        }
        return cards.stream()
            .map(QuestionCard::normalized)
            .filter(card -> !card.stemMd().isBlank())
            .toList();
    }

    private QuestionCard toCard(String stem, String answer, String source) {
        String cleanedAnswer = answer == null ? "" : answer.trim();
        return new QuestionCard(trimQuestion(stem), cleanedAnswer, inferTopics(source), "unknown", cleanedAnswer.isBlank());
    }

    private boolean startsQuestion(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.startsWith("q:")
            || lower.startsWith("q：")
            || line.startsWith("问题:")
            || line.startsWith("问题：")
            || line.startsWith("题目:")
            || line.startsWith("题目：");
    }

    private boolean startsAnswer(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.startsWith("a:")
            || lower.startsWith("a：")
            || line.startsWith("答案:")
            || line.startsWith("答案：")
            || line.startsWith("解析:")
            || line.startsWith("解析：");
    }

    private String stripPrefix(String line) {
        int colon = Math.max(line.indexOf(':'), line.indexOf('：'));
        return colon >= 0 ? line.substring(colon + 1).trim() : line;
    }

    private String trimQuestion(String value) {
        return value.replaceFirst("(?s)^#{1,6}\\s+", "").trim();
    }

    /**
     * 基于关键词粗略推断主题。
     *
     * <p>规则抽题的主题只是兜底标签；AI 抽题成功时会使用模型返回的主题。</p>
     */
    private List<String> inferTopics(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        List<String> topics = new ArrayList<>();
        if (lower.contains("spring")) {
            topics.add("Spring");
        }
        if (lower.contains("redis")) {
            topics.add("Redis");
        }
        if (lower.contains("sql") || lower.contains("mysql") || lower.contains("postgres") || text.contains("数据库")) {
            topics.add("数据库");
        }
        if (lower.contains("http") || lower.contains("tcp") || text.contains("网络")) {
            topics.add("网络");
        }
        if (lower.contains("java") || topics.isEmpty()) {
            topics.add("Java");
        }
        return topics;
    }
}
