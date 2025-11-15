package com.chat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.socket.server.standard.ServerEndpointExporter;

@SpringBootApplication
public class ChatApplication {

    public static void main(String[] args) {
        // This starts the entire web server
        SpringApplication.run(ChatApplication.class, args);
    }
}