package com.vht.iva.sync;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class EmployeeSyncApplication {
    public static void main(String[] args) {
        SpringApplication.run(EmployeeSyncApplication.class, args);
    }
}
