package ru.mcs.genus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class GenusApplication {

    public static void main(String[] args) {
        SpringApplication.run(GenusApplication.class, args);
    }
}
