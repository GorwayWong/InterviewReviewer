package com.gorway.interreview.topic;

import com.gorway.interreview.auth.SecurityUtils;
import com.gorway.interreview.topic.TopicDtos.TopicNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicService {

    private final TopicRepository topicRepository;
    private final TopicTreeCache topicTreeCache;

    public TopicService(TopicRepository topicRepository, TopicTreeCache topicTreeCache) {
        this.topicRepository = topicRepository;
        this.topicTreeCache = topicTreeCache;
    }

    @Transactional(readOnly = true)
    public List<TopicNode> tree() {
        UUID userId = SecurityUtils.currentUserId();
        List<TopicNode> cached = topicTreeCache.get(userId).orElse(null);
        if (cached != null) {
            return cached;
        }
        List<Topic> topics = topicRepository.findByUserIdOrderBySortOrderAscNameAsc(userId);
        Map<UUID, TopicNode> nodes = new LinkedHashMap<>();
        for (Topic topic : topics) {
            nodes.put(topic.getId(), TopicNode.from(topic));
        }
        List<TopicNode> roots = new ArrayList<>();
        for (Topic topic : topics) {
            TopicNode node = nodes.get(topic.getId());
            if (topic.getParentId() == null || !nodes.containsKey(topic.getParentId())) {
                roots.add(node);
            } else {
                nodes.get(topic.getParentId()).children().add(node);
            }
        }
        topicTreeCache.put(userId, roots);
        return roots;
    }
}
