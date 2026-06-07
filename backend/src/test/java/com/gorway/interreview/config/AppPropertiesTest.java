package com.gorway.interreview.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AppPropertiesTest {

    @Test
    void embeddingDimensionIsFixedAt1024() {
        AppProperties properties = new AppProperties();

        properties.getAi().getEmbedding().setDimension(1024);

        assertThat(properties.getAi().getEmbedding().getDimension()).isEqualTo(1024);
        assertThatThrownBy(() -> properties.getAi().getEmbedding().setDimension(768))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("fixed at 1024");
    }
}
