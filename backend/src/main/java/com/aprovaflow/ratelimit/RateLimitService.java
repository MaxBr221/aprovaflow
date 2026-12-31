package com.aprovaflow.ratelimit;

public interface RateLimitService {

    RateLimitDecision tryConsume(String bucketName, String key, RateLimitRule rule);
}
