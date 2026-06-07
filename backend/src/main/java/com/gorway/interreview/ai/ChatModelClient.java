package com.gorway.interreview.ai;

import java.util.Optional;

public interface ChatModelClient {

    boolean isConfigured();

    Optional<String> chatJson(String systemPrompt, String userPrompt);
}
