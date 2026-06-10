package com.gorway.interreview.topic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 主题接口响应模型。
 */
public final class TopicDtos {

    private TopicDtos() {
    }

    /**
     * 前端主题树节点。
     */
    public record TopicNode(UUID id, String name, String slug, List<TopicNode> children) {
        static TopicNode from(Topic topic) {
            return new TopicNode(topic.getId(), topic.getName(), topic.getSlug(), new ArrayList<>());
        }
    }
}
