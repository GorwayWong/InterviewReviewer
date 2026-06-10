package com.gorway.interreview.topic;

import com.gorway.interreview.common.Result;
import com.gorway.interreview.topic.TopicDtos.TopicNode;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 主题查询接口。
 */
@RestController
@RequestMapping("/api/topics")
public class TopicController {

    private final TopicService topicService;

    public TopicController(TopicService topicService) {
        this.topicService = topicService;
    }

    @GetMapping("/tree")
    public Result<List<TopicNode>> tree() {
        return Result.ok(topicService.tree());
    }
}
