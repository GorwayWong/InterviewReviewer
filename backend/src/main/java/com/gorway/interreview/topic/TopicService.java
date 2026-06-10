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

/**
 * 主题树查询服务。
 *
 * <p>主题目前主要由导入流程根据题卡 topics 自动创建；练习页通过主题树筛选复习卡。</p>
 */
@Service
public class TopicService {

    private final TopicRepository topicRepository;
    private final TopicTreeCache topicTreeCache;

    public TopicService(TopicRepository topicRepository, TopicTreeCache topicTreeCache) {
        this.topicRepository = topicRepository;
        this.topicTreeCache = topicTreeCache;
    }

    /**
     * 构建当前用户的主题树。
     *
     * <p>数据库按 sortOrder/name 排序后，本方法在内存中把平铺主题组装成树。
     * 如果 parentId 缺失或父节点不存在，就把该主题作为根节点返回，避免坏引用导致节点不可见。</p>
     */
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
