package com.cooking.agent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 厨神小助 · Spring AI Alibaba 启动入口
 */
@SpringBootApplication
@MapperScan("com.cooking.agent.repository")
@EnableScheduling
public class CookingAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(CookingAiApplication.class, args);
    }
}
