package com.devpedrogo.aimoviesearcher.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        SimpleCacheManager cacheManager = new SimpleCacheManager();
        cacheManager.setCaches(List.of(
                cache("ai-search", 100, Duration.ofMinutes(5)),
                cache("tmdb-search", 250, Duration.ofMinutes(15)),
                cache("tmdb-genres", 2, Duration.ofHours(24)),
                cache("tmdb-browse", 500, Duration.ofMinutes(15)),
                cache("tmdb-title-details", 250, Duration.ofHours(1)),
                cache("tmdb-discovery", 100, Duration.ofMinutes(15)),
                cache("tmdb-recommendations", 100, Duration.ofMinutes(15))));
        return cacheManager;
    }

    private Cache cache(String name, long maximumSize, Duration expiration) {
        return new CaffeineCache(name, Caffeine.newBuilder()
                .maximumSize(maximumSize)
                .expireAfterWrite(expiration)
                .recordStats()
                .build());
    }
}
