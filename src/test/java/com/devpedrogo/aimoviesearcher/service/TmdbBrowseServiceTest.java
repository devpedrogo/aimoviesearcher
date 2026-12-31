package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.GenreDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TmdbBrowseServiceTest {

    @Test
    @DisplayName("Lista gêneros para o tipo de mídia solicitado")
    void listsGenresForMediaType() {
        AtomicReference<URI> requestedUri = new AtomicReference<>();
        TmdbService service = service(request -> {
            requestedUri.set(request.url());
            return jsonResponse("{\"genres\":[{\"id\":28,\"name\":\"Ação\"},{\"id\":12,\"name\":\"Aventura\"}]}");
        });

        List<GenreDto> result = service.getGenres("TV");

        assertEquals(List.of(new GenreDto(28L, "Ação"), new GenreDto(12L, "Aventura")), result);
        assertEquals("/genre/tv/list", requestedUri.get().getPath());
        assertTrue(requestedUri.get().getQuery().contains("language=pt-BR"));
    }

    @Test
    @DisplayName("Filtra descoberta por gênero e preserva o tipo na resposta")
    void discoversMoviesByGenreAndPage() {
        AtomicReference<URI> requestedUri = new AtomicReference<>();
        TmdbService service = service(request -> {
            requestedUri.set(request.url());
            return jsonResponse("""
                    {"page":2,"results":[{"id":27205,"title":"A Origem","original_title":"Inception","poster_path":"/poster.jpg","release_date":"2010-07-15","vote_average":8.3}],"total_pages":9,"total_results":172}
                    """);
        });

        TmdbSearchResponseDto result = service.discover("movie", 878L, 2);

        assertEquals(2, result.page());
        assertEquals(9, result.totalPages());
        assertEquals(172, result.totalResults());
        assertEquals("movie", result.results().getFirst().mediaType());
        assertEquals("A Origem", result.results().getFirst().title());
        assertEquals("/discover/movie", requestedUri.get().getPath());
        assertTrue(requestedUri.get().getQuery().contains("with_genres=878"));
        assertTrue(requestedUri.get().getQuery().contains("page=2"));
    }

    @Test
    @DisplayName("Carrega títulos populares sem exigir gênero")
    void discoversPopularTvWithoutGenre() {
        AtomicReference<URI> requestedUri = new AtomicReference<>();
        TmdbService service = service(request -> {
            requestedUri.set(request.url());
            return jsonResponse("{\"page\":1,\"results\":[{\"id\":1399,\"name\":\"Série\",\"original_name\":\"Original\",\"first_air_date\":\"2011-04-17\"}],\"total_pages\":1,\"total_results\":1}");
        });

        TmdbSearchResponseDto result = service.discover("tv", null, null);
        assertEquals("tv", result.results().getFirst().mediaType());
        assertEquals("Série", result.results().getFirst().name());
        assertEquals("Original", result.results().getFirst().originalTitle());
        assertEquals("/discover/tv", requestedUri.get().getPath());
        assertFalse(requestedUri.get().getQuery().contains("with_genres"));
        assertTrue(requestedUri.get().getQuery().contains("page=1"));
        assertTrue(requestedUri.get().getQuery().contains("sort_by=popularity.desc"));
    }

    @Test
    @DisplayName("Rejeita tipo, gênero e página inválidos antes de acessar o TMDB")
    void rejectsInvalidBrowseParameters() {
        AtomicInteger requests = new AtomicInteger();
        TmdbService service = service(request -> {
            requests.incrementAndGet();
            return jsonResponse("{}");
        });

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> service.getGenres("person")),
                () -> assertThrows(IllegalArgumentException.class, () -> service.discover("person", null, 1)),
                () -> assertThrows(IllegalArgumentException.class, () -> service.discover("movie", 0L, 1)),
                () -> assertThrows(IllegalArgumentException.class, () -> service.discover("movie", null, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> service.discover("movie", null, 501)));
        assertEquals(0, requests.get());
    }

    private static TmdbService service(ExchangeFunction exchangeFunction) {
        return new TmdbService(WebClient.builder()
                .baseUrl("https://tmdb.test")
                .exchangeFunction(exchangeFunction)
                .build());
    }

    private static Mono<ClientResponse> jsonResponse(String body) {
        return Mono.just(ClientResponse.create(HttpStatus.OK)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .body(body)
                .build());
    }
}
