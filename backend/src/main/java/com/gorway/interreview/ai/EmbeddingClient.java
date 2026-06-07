package com.gorway.interreview.ai;

import java.util.List;
import java.util.Optional;

public interface EmbeddingClient {

    boolean isConfigured();

    Optional<EmbeddingResult> embed(String input);

    record EmbeddingResult(String provider, String model, Integer dimension, List<Double> vector) {
    }
}
