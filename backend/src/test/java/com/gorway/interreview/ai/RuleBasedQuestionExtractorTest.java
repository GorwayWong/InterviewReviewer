package com.gorway.interreview.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class RuleBasedQuestionExtractorTest {

    private final RuleBasedQuestionExtractor extractor = new RuleBasedQuestionExtractor();

    @Test
    void extractsQuestionAndAnswerPairs() {
        List<QuestionCard> cards = extractor.extract("""
            Q: Spring Bean 生命周期是什么？
            A: 创建、属性填充、初始化、使用、销毁。
            """);

        assertThat(cards).hasSize(1);
        assertThat(cards.get(0).stemMd()).contains("Spring Bean");
        assertThat(cards.get(0).answerMd()).contains("初始化");
        assertThat(cards.get(0).topics()).contains("Spring");
        assertThat(cards.get(0).needsAnswer()).isFalse();
    }

    @Test
    void fallsBackToSingleNeedsAnswerCard() {
        List<QuestionCard> cards = extractor.extract("### Java HashMap 扩容机制");

        assertThat(cards).hasSize(1);
        assertThat(cards.get(0).stemMd()).contains("Java HashMap");
        assertThat(cards.get(0).needsAnswer()).isTrue();
    }
}
