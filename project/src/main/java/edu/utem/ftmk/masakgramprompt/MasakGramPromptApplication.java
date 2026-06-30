package edu.utem.ftmk.masakgramprompt;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * MasakGramPromptApplication
 *
 * Entry point for the MasakGramPrompt Spring Boot application.
 *
 * @EnableAsync enables Spring's async task execution so that
 * experiment runs do not block the HTTP request thread —
 * preventing AsyncRequestNotUsableException when experiments
 * take several minutes to complete.
 *
 * @EnableScheduling enables Spring's @Scheduled tasks — used by
 * BatchProgressLogger to print a periodic batch-progress heartbeat
 * to the console.
 *
 * Package : edu.utem.ftmk.masakgramprompt
 * Project : BITP 3123 — Group 3
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class MasakGramPromptApplication {

    public static void main(String[] args) {
        SpringApplication.run(MasakGramPromptApplication.class, args);
    }
}