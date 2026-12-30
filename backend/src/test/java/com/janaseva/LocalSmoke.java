package com.janaseva;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import javax.sql.DataSource;

// Explicit local Compose smoke check, outside the isolated Maven suite.
public class LocalSmoke {
    public static void main(String[] args) throws Exception {
        try (var context = SpringApplication.run(JanaSeva.class);
             var sql = context.getBean(DataSource.class).getConnection();
             var redis = context.getBean(StringRedisTemplate.class).getConnectionFactory().getConnection()) {
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            if (port != Integer.parseInt(System.getenv("PORT")) || !sql.isValid(3)
                    || !"PONG".equals(redis.ping())) throw new IllegalStateException("Smoke check failed");
            System.out.println("Local smoke PASS " + port);
        }
    }
}
