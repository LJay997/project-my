package com.qq.ijay997.miniodemo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.qq.ijay997.miniodemo.config.MinioProperties;

@SpringBootApplication
@EnableConfigurationProperties(MinioProperties.class)
public class MinioDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(MinioDemoApplication.class, args);
    }
}
