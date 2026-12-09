package com.g4.mscertificationdmia;

import com.g4.mscertificationdmia.service.ComplementProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(ComplementProperties.class)
public class MsCertificationDmIaApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsCertificationDmIaApplication.class, args);
    }

}
