package com.resilientpay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ResilientPayApplication {
    public static void main(String[] args) {
        SpringApplication.run(ResilientPayApplication.class, args);
    }
}
