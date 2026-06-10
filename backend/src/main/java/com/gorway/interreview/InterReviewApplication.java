package com.gorway.interreview;

import com.gorway.interreview.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * InterReview 后端启动类。
 *
 * <p>启用配置属性绑定和异步能力，支撑导入任务在线程池中后台执行。</p>
 */
@EnableAsync
@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class InterReviewApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterReviewApplication.class, args);
    }
}
