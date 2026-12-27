package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.TitleDetailsDto;
import com.devpedrogo.aimoviesearcher.exception.TitleNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TitleDetailsServiceTest {

    @Test
    @DisplayName("Combina detalhes, elenco e provedores da região solicitada")
    void combinesDetailsAndRegionalProviders() {
        List<String> paths = new ArrayList<>();
        WebClient client = client(request -> {
            paths.add(request.url().getPath());
            String body = request.url().getPath().endsWith("/watch/providers")
                    ? """
                    {"id":27205,"results":{"BR":{"link":"https://www.themoviedb.org/movie/27205/watch?locale=BR", "flatrate":[{"provider_id":8,"provider_name":"Netflix","logo_path":"/netflix.png","display_priority":1}],"rent":[],"buy":[],"free":[],"ads":[]}}}
                    """
                    : """
                    {"id":27205,"title":"A Origem","original_title":"Inception","overview":"Sonhos dentro de sonhos.","tagline":"Sua mente é a cena do crime.","genres":[{"id":878,"name":"Ficção científica"}],"poster_path":"/poster.jpg","backdrop_path":"/backdrop.jpg","release_date":"2010-07-15","runtime":148,"status":"Released","vote_average":8.373,"vote_count":40000,"credits":{"cast":[{"id":1,"name":"Leonardo DiCaprio","character":"Cobb","profile_path":"/leo.jpg"}]}}
                    """;
            return jsonResponse(HttpStatus.OK, body);
        });

        TitleDetailsDto result = new TmdbService(client).getTitleDetails("movie", 27205L, "br");

        assertEquals("movie", result.mediaType());
        assertEquals("A Origem", result.title());
        assertEquals(148, result.runtimeMinutes());
        assertEquals("Ficção científica", result.genres().getFirst().name());
        assertEquals("Leonardo DiCaprio", result.cast().getFirst().name());
        assertEquals("BR", result.watchAvailability().region());
        assertEquals("JustWatch", result.watchAvailability().source());
        assertEquals("Netflix", result.watchAvailability().subscription().getFirst().name());
        assertEquals(List.of("/movie/27205", "/movie/27205/watch/providers"), paths);
    }

    @Test
    @DisplayName("Retorna listas vazias quando não há provedores para a região")
    void returnsEmptyAvailabilityWhenRegionHasNoProviders() {
        WebClient client = client(request -> jsonResponse(HttpStatus.OK,
                request.url().getPath().endsWith("/watch/providers")
                        ? "{\"id\":27205,\"results\":{}}"
                        : "{\"id\":27205,\"title\":\"A Origem\"}"));

        TitleDetailsDto result = new TmdbService(client).getTitleDetails("movie", 27205L, "BR");

        assertNotNull(result.watchAvailability());
        assertEquals("BR", result.watchAvailability().region());
        assertNull(result.watchAvailability().link());
        assertTrue(result.watchAvailability().subscription().isEmpty());
        assertTrue(result.watchAvailability().free().isEmpty());
        assertTrue(result.watchAvailability().ads().isEmpty());
        assertTrue(result.watchAvailability().rent().isEmpty());
        assertTrue(result.watchAvailability().buy().isEmpty());
    }

    @Test
    @DisplayName("Consulta detalhes de séries e mantém os campos específicos de temporada")
    void mapsTvSeriesDetails() {
        WebClient client = client(request -> jsonResponse(HttpStatus.OK,
                request.url().getPath().endsWith("/watch/providers")
                        ? "{\"id\":1399,\"results\":{}}"
                        : """
                        {"id":1399,"name":"Game of Thrones","original_name":"Game of Thrones","first_air_date":"2011-04-17","episode_run_time":[50,60],"number_of_seasons":8,"number_of_episodes":73,"genres":[]}
                        """));

        TitleDetailsDto result = new TmdbService(client).getTitleDetails("tv", 1399L, null);

        assertEquals("tv", result.mediaType());
        assertEquals("Game of Thrones", result.title());
        assertEquals(List.of(50, 60), result.episodeRuntimeMinutes());
        assertEquals(8, result.numberOfSeasons());
        assertEquals(73, result.numberOfEpisodes());
        assertEquals("BR", result.watchAvailability().region());
    }

    @Test
    @DisplayName("Rejeita tipo, ID e região inválidos sem chamar o TMDB")
    void rejectsInvalidInputBeforeCallingTmdb() {
        AtomicInteger requests = new AtomicInteger();
        WebClient client = client(request -> {
            requests.incrementAndGet();
            return jsonResponse(HttpStatus.OK, "{}");
        });
        TmdbService service = new TmdbService(client);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> service.getTitleDetails("person", 27205L, "BR")),
                () -> assertThrows(IllegalArgumentException.class, () -> service.getTitleDetails("movie", 0L, "BR")),
                () -> assertThrows(IllegalArgumentException.class, () -> service.getTitleDetails("tv", 1399L, "BRA")));
        assertEquals(0, requests.get());
    }

    @Test
    @DisplayName("Converte título inexistente no TMDB em exceção de não encontrado")
    void mapsTmdbNotFoundToTitleNotFound() {
        WebClient client = client(request -> Mono.just(ClientResponse.create(HttpStatus.NOT_FOUND).build()));

        assertThrows(TitleNotFoundException.class,
                () -> new TmdbService(client).getTitleDetails("movie", 27205L, "BR"));
    }

    private static WebClient client(ExchangeFunction exchangeFunction) {
        return WebClient.builder()
                .baseUrl("https://tmdb.test")
                .exchangeFunction(exchangeFunction)
                .build();
    }

    private static Mono<ClientResponse> jsonResponse(HttpStatus status, String body) {
        return Mono.just(ClientResponse.create(status)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .body(body)
                .build());
    }
}
