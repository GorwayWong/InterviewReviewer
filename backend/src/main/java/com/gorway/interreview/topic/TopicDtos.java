package com.gorway.interreview.topic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class TopicDtos {

    private TopicDtos() {
    }

    public record TopicNode(UUID id, String name, String slug, List<TopicNode> children) {
        static TopicNode from(Topic topic) {
            return new TopicNode(topic.getId(), topic.getName(), topic.getSlug(), new ArrayList<>());
        }
    }
}
