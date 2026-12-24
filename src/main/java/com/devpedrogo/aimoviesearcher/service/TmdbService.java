package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.exception.TmdbApiException;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;

@Service
public class TmdbService {

    private final WebClient tmdbWebClient;

    /**
     * Inicializa o serviço responsável pelas consultas à API do TMDB.
     *
     * @param tmdbWebClient cliente HTTP configurado para acessar o TMDB
     */
    public TmdbService(WebClient tmdbWebClient) {
        this.tmdbWebClient = tmdbWebClient;
    }

    /**
     * Busca filmes e séries pelo título ou termo informado.
     *
     * @param query texto utilizado na consulta ao TMDB
     * @param year ano opcional usado para filtrar os resultados pela data de lançamento
     * @param language idioma da resposta; quando nulo, utiliza o idioma português brasileiro
     * @return resposta da busca contendo os resultados encontrados
     * @throws TmdbApiException quando ocorre uma falha durante a consulta ao TMDB
     */
    public TmdbSearchResponseDto searchMulti(String query, String year, String language) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Informe um título ou termo para a busca.");
        }
        String normalizedQuery = query.strip();
        String normalizedYear = year == null || year.isBlank() ? null : year.strip();
        if (normalizedYear != null && !normalizedYear.matches("[0-9]{4}")) {
            throw new IllegalArgumentException("O ano deve conter quatro dígitos.");
        }
        try {
            TmdbSearchResponseDto rawResponse = tmdbWebClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/search/multi")
                            .queryParam("query", normalizedQuery)
                            .queryParam("language", language != null ? language : "pt-BR")
                            .queryParam("include_adult", false)
                            .build())
                    .retrieve()
                    .bodyToMono(TmdbSearchResponseDto.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();

            if (normalizedYear != null && rawResponse != null && rawResponse.results() != null) {
                List<TmdbMediaDto> filteredResults = rawResponse.results().stream()
                        .filter(media -> {
                            String date = media.getDisplayDate();
                            return date != null && date.startsWith(normalizedYear + "-");
                        })
                        .toList();

                return new TmdbSearchResponseDto(
                        rawResponse.page(),
                        filteredResults,
                        rawResponse.totalPages(),
                        filteredResults.size()
                );
            }

            return rawResponse;
        } catch (Exception e) {
            throw new TmdbApiException("Falha na consulta de mídia na API do TMDB.", e);
        }
    }

    /**
     * Recupera filmes ou séries pelas palavras-chave de enredo do TMDB.
     *
     * @param keywords termos em inglês extraídos da descrição
     * @param mediaType tipo solicitado, ou multi para ambos
     * @param year ano opcional de lançamento ou estreia
     * @return candidatos encontrados no catálogo
     */
    public List<TmdbMediaDto> discoverByKeywords(List<String> keywords, String mediaType, String year) {
        if (keywords == null || keywords.isEmpty()) return List.of();
        try {
            List<Long> ids = new ArrayList<>();
            for (String keyword : keywords.stream().limit(3).toList()) {
                if (keyword == null || keyword.isBlank()) continue;
                KeywordResponse response = tmdbWebClient.get()
                        .uri(builder -> builder.path("/search/keyword").queryParam("query", keyword).build())
                        .retrieve().bodyToMono(KeywordResponse.class)
                        .timeout(Duration.ofSeconds(10)).block();
                if (response != null && response.results() != null) {
                    response.results().stream()
                            .filter(item -> keyword.equalsIgnoreCase(item.name()))
                            .map(Keyword::id).findFirst()
                            .filter(id -> !ids.contains(id)).ifPresent(ids::add);
                }
            }
            List<String> types = "movie".equalsIgnoreCase(mediaType) ? List.of("movie")
                    : "tv".equalsIgnoreCase(mediaType) ? List.of("tv") : List.of("movie", "tv");
            Map<String, TmdbMediaDto> results = new LinkedHashMap<>();
            for (int first = 0; first < ids.size(); first++) {
                for (int second = first + 1; second < ids.size(); second++) {
                    String pair = ids.get(first) + "," + ids.get(second);
                    for (String type : types) {
                        addDiscovered(results, discover(type, pair, year), type);
                    }
                }
            }
            for (Long id : ids) {
                for (String type : types) {
                    addDiscovered(results, discover(type, id.toString(), year), type);
                }
            }
            return results.values().stream().limit(36).toList();
        } catch (Exception e) {
            throw new TmdbApiException("Falha na busca por palavras-chave no TMDB.", e);
        }
    }

    private record Keyword(Long id, String name) {}
    private record KeywordResponse(List<Keyword> results) {}

    private TmdbSearchResponseDto discover(String type, String keywords, String year) {
        return tmdbWebClient.get()
                .uri(builder -> {
                    builder.path("/discover/" + type)
                            .queryParam("with_keywords", keywords)
                            .queryParam("sort_by", "popularity.desc")
                            .queryParam("language", "pt-BR")
                            .queryParam("include_adult", false);
                    if (year != null && !year.isBlank()) {
                        builder.queryParam("movie".equals(type) ? "primary_release_year" : "first_air_date_year", year);
                    }
                    return builder.build();
                })
                .retrieve().bodyToMono(TmdbSearchResponseDto.class)
                .timeout(Duration.ofSeconds(10)).block();
    }

    private void addDiscovered(Map<String, TmdbMediaDto> results, TmdbSearchResponseDto response, String type) {
        if (response == null || response.results() == null) return;
        for (TmdbMediaDto item : response.results().stream().limit(6).toList()) {
            if (item == null || item.id() == null) continue;
            TmdbMediaDto media = new TmdbMediaDto(item.id(), item.title(), item.name(),
                    item.originalTitle(), type, item.overview(), item.posterPath(),
                    item.releaseDate(), item.firstAirDate(), item.voteAverage());
            results.putIfAbsent(type + ":" + item.id(), media);
        }
    }

    /**
     * Obtém mídias recomendadas com base em um filme ou série existente.
     *
     * @param id identificador da mídia no TMDB
     * @param mediaType tipo da mídia; "movie" identifica filmes e os demais valores identificam séries
     * @return lista de recomendações
     * @throws TmdbApiException quando a consulta falha
     */
    public List<TmdbMediaDto> getRecommendations(Long id, String mediaType) {
        try {
            String path = "movie".equalsIgnoreCase(mediaType) 
                    ? "/movie/" + id + "/recommendations" 
                    : "/tv/" + id + "/recommendations";

            TmdbSearchResponseDto response = tmdbWebClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path(path)
                            .queryParam("language", "pt-BR")
                            .build())
                    .retrieve()
                    .bodyToMono(TmdbSearchResponseDto.class)
                    .timeout(Duration.ofSeconds(5))
                    .block();

            return response != null && response.results() != null ? response.results() : List.of();
        } catch (Exception e) {
            throw new TmdbApiException("Falha ao consultar recomendações no TMDB.", e);
        }
    }
}