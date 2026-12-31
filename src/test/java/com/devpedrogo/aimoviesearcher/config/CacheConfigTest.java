package com.devpedrogo.aimoviesearcher.config;

import com.devpedrogo.aimoviesearcher.service.TmdbService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CacheConfigTest {

    @Test
    @DisplayName("Reutiliza a busca TMDB em cache para consultas equivalentes")
    void cachesTmdbSearchResults() {
        AtomicInteger requests = new AtomicInteger();
        WebClient client = client(requests, false);

        try (var context = cachingContext(client)) {
            TmdbService service = context.getBean(TmdbService.class);

            service.searchMulti("Alien", null, "pt-BR");
            service.searchMulti(" alien ", null, "pt-BR");

            assertEquals(1, requests.get());
            CacheManager cacheManager = context.getBean(CacheManager.class);
            assertNotNull(cacheManager.getCache("tmdb-search"));
            assertNotNull(cacheManager.getCache("tmdb-genres"));
            assertNotNull(cacheManager.getCache("tmdb-browse"));
            assertNotNull(cacheManager.getCache("ai-search"));
        }
    }

    @Test
    @DisplayName("Não armazena no cache uma falha do TMDB")
    void doesNotCacheTmdbFailures() {
        AtomicInteger requests = new AtomicInteger();
        WebClient client = client(requests, true);

        try (var context = cachingContext(client)) {
            TmdbService service = context.getBean(TmdbService.class);

            assertThrows(RuntimeException.class, () -> service.searchMulti("Alien", null, "pt-BR"));
            assertNotNull(service.searchMulti("Alien", null, "pt-BR"));

            assertEquals(2, requests.get());
        }
    }

    private static AnnotationConfigApplicationContext cachingContext(WebClient client) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.registerBean(TmdbService.class, () -> new TmdbService(client));
        context.register(CacheConfig.class);
        context.refresh();
        return context;
    }

    private static WebClient client(AtomicInteger requests, boolean failFirstRequest) {
        return WebClient.builder()
                .baseUrl("https://tmdb.test")
                .exchangeFunction(request -> {
                    int requestNumber = requests.incrementAndGet();
                    if (failFirstRequest && requestNumber == 1) {
                        return Mono.just(ClientResponse.create(HttpStatus.SERVICE_UNAVAILABLE).build());
                    }
                    return Mono.just(ClientResponse.create(HttpStatus.OK)
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .body("{\"page\":1,\"results\":[],\"total_pages\":0,\"total_results\":0}")
                            .build());
                })
                .build();
    }
}
