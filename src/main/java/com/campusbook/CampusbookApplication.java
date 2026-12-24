package com.campusbook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CampusbookApplication {

	public static void main(String[] args) {
		SpringApplication.run(CampusbookApplication.class, args);
	}

}
