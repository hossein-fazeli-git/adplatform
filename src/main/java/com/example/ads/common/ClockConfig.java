package com.example.ads.common;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** All "now" and "today" values come from this UTC clock so rules are testable. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
