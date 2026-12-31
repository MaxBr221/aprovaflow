package com.aprovaflow.ratelimit;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    @Bean
    public RateLimitService rateLimitService(Clock clock, RateLimitProperties properties) {
        return new InMemoryTokenBucketRateLimitService(clock, properties.maxBuckets());
    }

    @Bean
    public ClientIpResolver clientIpResolver(RateLimitProperties properties) {
        return new ClientIpResolver(properties.trustProxyHeaders());
    }
}
