package com.example.reviewsensebackend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class ReviewSenseBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReviewSenseBackendApplication.class, args);
    }

}
