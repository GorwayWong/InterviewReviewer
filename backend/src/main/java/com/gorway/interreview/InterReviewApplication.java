package com.gorway.interreview;

import com.gorway.interreview.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class InterReviewApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterReviewApplication.class, args);
    }
}
