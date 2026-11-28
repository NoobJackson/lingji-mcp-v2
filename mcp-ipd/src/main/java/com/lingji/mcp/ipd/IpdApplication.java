package com.lingji.mcp.ipd;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.lingji.mcp")
public class IpdApplication {
    public static void main(String[] args) {
        SpringApplication.run(IpdApplication.class, args);
    }
}
