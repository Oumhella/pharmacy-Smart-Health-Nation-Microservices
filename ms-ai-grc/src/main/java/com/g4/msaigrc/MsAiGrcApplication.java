package com.g4.msaigrc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MsAiGrcApplication {
    public static void main(String[] args) {
        SpringApplication.run(MsAiGrcApplication.class, args);
    }
}
