package com.fitbridge.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.mysql.MySQLContainer;

/** 실제 MySQL을 Docker로 띄워 전체 구성을 확인하는 테스트. 같은 설정을 쓰는 테스트끼리 서버와 DB를 함께 쓴다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import(IntegrationTest.MySqlConfig.class)
public @interface IntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    class MySqlConfig {

        @Bean
        @ServiceConnection
        MySQLContainer mysql() {
            // compose.yaml과 같은 버전을 쓴다.
            return new MySQLContainer("mysql:8.4");
        }
    }
}
