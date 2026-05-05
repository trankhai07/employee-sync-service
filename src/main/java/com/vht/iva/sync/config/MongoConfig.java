package com.vht.iva.sync.config;

import com.mongodb.ConnectionString;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.mongo.MongoConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Configuration
public class MongoConfig {

    @Value("${mongo.host:localhost}")
    private String host;

    @Value("${mongo.port:27017}")
    private int port;

    @Value("${mongo.username:}")
    private String username;

    @Value("${mongo.password:}")
    private String password;

    @Value("${mongo.database:employee_sync}")
    private String database;

    @Value("${mongo.auth-database:admin}")
    private String authDatabase;

    @Bean
    public MongoConnectionDetails mongoConnectionDetails() {
        String uri = "mongodb://"
                + encode(username) + ":" + encode(password)
                + "@" + host + ":" + port
                + "/" + database
                + "?authSource=" + encode(authDatabase);
        ConnectionString cs = new ConnectionString(uri);
        return () -> cs;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
