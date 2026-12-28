package com.campusbook;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * The whole application with a real, temporary PostgreSQL. For the classes named "...IT", which only
 * run with "mvnw verify". MockMvc is always there, so most classes share one Spring context. A plain @SpringBootTest would have no database (see config/application.properties).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
public @interface IntegrationTest {
}
