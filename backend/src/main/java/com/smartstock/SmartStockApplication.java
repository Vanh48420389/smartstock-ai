package com.smartstock;

import com.smartstock.common.storage.StorageProperties;
import com.smartstock.module.ai.client.AiProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the SmartStock AI backend application.
 */
@SpringBootApplication
@EnableConfigurationProperties({AiProperties.class, StorageProperties.class})
public class SmartStockApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartStockApplication.class, args);
    }
}
