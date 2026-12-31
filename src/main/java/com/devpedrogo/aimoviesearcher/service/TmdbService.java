package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.dto.TitleDetailsDto;
import com.devpedrogo.aimoviesearcher.dto.GenreDto;
import com.devpedrogo.aimoviesearcher.exception.TmdbApiException;
import com.devpedrogo.aimoviesearcher.exception.TitleNotFoundException;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Locale;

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
    @Cacheable(cacheNames = "tmdb-search",
            key = "(#query == null ? '' : #query.strip().toLowerCase()) + '|' + (#year == null ? '' : #year.strip()) + '|' + (#language == null ? 'pt-BR' : #language)")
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
     * Lista os gêneros do TMDB para um tipo de mídia e idioma.
     *
     * @param mediaType tipo da mídia: movie ou tv
     * @return gêneros localizados em português brasileiro
     * @throws IllegalArgumentException quando o tipo não é movie ou tv
     * @throws TmdbApiException quando o TMDB falha
     */
    @Cacheable(cacheNames = "tmdb-genres",
            key = "#mediaType == null ? '' : #mediaType.strip().toLowerCase()")
    public List<GenreDto> getGenres(String mediaType) {
        String normalizedType = normalizeBrowseType(mediaType);
        try {
            TmdbGenreResponse response = tmdbWebClient.get()
                    .uri(builder -> builder.path("/genre/" + normalizedType + "/list")
                            .queryParam("language", "pt-BR")
                            .build())
                    .retrieve()
                    .bodyToMono(TmdbGenreResponse.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();
            if (response == null || response.genres() == null) return List.of();
            return response.genres().stream()
                    .map(genre -> new GenreDto(genre.id(), genre.name()))
                    .toList();
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException illegalArgumentException) throw illegalArgumentException;
            throw new TmdbApiException("Falha ao consultar gêneros no TMDB.", e);
        }
    }

    /**
     * Descobre títulos populares ou filtrados por gênero, preservando o formato usado pelas buscas.
     *
     * @param mediaType tipo da mídia: movie ou tv
     * @param genreId identificador opcional do gênero
     * @param requestedPage página solicitada, entre 1 e 500; usa 1 quando nula
     * @return página de resultados com o tipo de mídia preenchido em cada item
     * @throws IllegalArgumentException quando tipo, gênero ou página são inválidos
     * @throws TmdbApiException quando o TMDB falha
     */
    @Cacheable(cacheNames = "tmdb-browse",
            key = "(#mediaType == null ? '' : #mediaType.strip().toLowerCase()) + '|' + #genreId + '|' + (#requestedPage == null ? 1 : #requestedPage)")
    public TmdbSearchResponseDto discover(String mediaType, Long genreId, Integer requestedPage) {
        String normalizedType = normalizeBrowseType(mediaType);
        if (genreId != null && genreId <= 0) {
            throw new IllegalArgumentException("O identificador do gênero deve ser positivo.");
        }
        int page = requestedPage == null ? 1 : requestedPage;
        if (page < 1 || page > 500) {
            throw new IllegalArgumentException("A página deve estar entre 1 e 500.");
        }

        try {
            TmdbSearchResponseDto response = tmdbWebClient.get()
                    .uri(builder -> {
                        builder.path("/discover/" + normalizedType)
                                .queryParam("language", "pt-BR")
                                .queryParam("include_adult", false)
                                .queryParam("sort_by", "popularity.desc")
                                .queryParam("page", page);
                        if (genreId != null) builder.queryParam("with_genres", genreId);
                        return builder.build();
                    })
                    .retrieve()
                    .bodyToMono(TmdbSearchResponseDto.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();
            if (response == null) return new TmdbSearchResponseDto(page, List.of(), 0, 0);

            List<TmdbMediaDto> results = response.results() == null ? List.of()
                    : response.results().stream()
                            .filter(media -> media != null)
                            .map(media -> new TmdbMediaDto(media.id(), media.title(), media.name(),
                                    media.originalTitle(), normalizedType, media.overview(), media.posterPath(),
                                    media.releaseDate(), media.firstAirDate(), media.voteAverage()))
                            .toList();
            return new TmdbSearchResponseDto(response.page(), results, response.totalPages(), response.totalResults());
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException illegalArgumentException) throw illegalArgumentException;
            throw new TmdbApiException("Falha ao explorar títulos no TMDB.", e);
        }
    }

    private String normalizeBrowseType(String mediaType) {
        String normalizedType = mediaType == null ? "" : mediaType.strip().toLowerCase(Locale.ROOT);
        if (!"movie".equals(normalizedType) && !"tv".equals(normalizedType)) {
            throw new IllegalArgumentException("O tipo deve ser 'movie' ou 'tv'.");
        }
        return normalizedType;
    }

    /**
     * Carrega os detalhes de um título e agrega as plataformas que o oferecem na região solicitada.
     * A consulta de disponibilidade usa dados fornecidos pelo JustWatch via TMDB.
     *
     * @param mediaType tipo da mídia: movie ou tv
     * @param id identificador do título no TMDB
     * @param region país da disponibilidade no formato ISO 3166-1; BR quando não informado
     * @return detalhes normalizados e provedores separados por modalidade
     * @throws IllegalArgumentException quando tipo, identificador ou região são inválidos
     * @throws TitleNotFoundException quando o TMDB não encontra o título
     * @throws TmdbApiException quando uma consulta ao TMDB falha
     */
    @Cacheable(cacheNames = "tmdb-title-details",
            key = "(#mediaType == null ? '' : #mediaType.strip().toLowerCase()) + '|' + #id + '|' + (#region == null || #region.isBlank() ? 'BR' : #region.strip().toUpperCase())")
    public TitleDetailsDto getTitleDetails(String mediaType, Long id, String region) {
        String normalizedType = mediaType == null ? "" : mediaType.strip().toLowerCase(Locale.ROOT);
        if (!"movie".equals(normalizedType) && !"tv".equals(normalizedType)) {
            throw new IllegalArgumentException("O tipo deve ser 'movie' ou 'tv'.");
        }
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("O identificador do título deve ser positivo.");
        }
        String normalizedRegion = region == null || region.isBlank()
                ? "BR" : region.strip().toUpperCase(Locale.ROOT);
        if (!normalizedRegion.matches("[A-Z]{2}")) {
            throw new IllegalArgumentException("A região deve usar um código ISO de dois caracteres.");
        }

        try {
            TmdbTitleDetails details = tmdbWebClient.get()
                    .uri(builder -> builder.path("/" + normalizedType + "/" + id)
                            .queryParam("language", "pt-BR")
                            .queryParam("append_to_response", "credits")
                            .build())
                    .retrieve()
                    .bodyToMono(TmdbTitleDetails.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();
            if (details == null) {
                throw new TitleNotFoundException("Título não encontrado no TMDB.", null);
            }

            TmdbWatchProviders providers = tmdbWebClient.get()
                    .uri(builder -> builder.path("/" + normalizedType + "/" + id + "/watch/providers").build())
                    .retrieve()
                    .bodyToMono(TmdbWatchProviders.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();

            ProviderRegion regionalProviders = providers == null || providers.results() == null
                    ? null : providers.results().get(normalizedRegion);
            return mapTitleDetails(details, normalizedType, normalizedRegion, regionalProviders);
        } catch (WebClientResponseException.NotFound e) {
            throw new TitleNotFoundException("Título não encontrado no TMDB.", e);
        } catch (TitleNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new TmdbApiException("Falha ao consultar os detalhes do título no TMDB.", e);
        }
    }

    private TitleDetailsDto mapTitleDetails(TmdbTitleDetails details, String mediaType,
                                             String region, ProviderRegion regionalProviders) {
        List<TitleDetailsDto.Genre> genres = details.genres() == null ? List.of()
                : details.genres().stream().map(genre -> new TitleDetailsDto.Genre(genre.id(), genre.name())).toList();
        List<TitleDetailsDto.CastMember> cast = details.credits() == null || details.credits().cast() == null
                ? List.of()
                : details.credits().cast().stream().filter(member -> member.id() != null)
                        .limit(10)
                        .map(member -> new TitleDetailsDto.CastMember(
                                member.id(), member.name(), member.character(), member.profilePath()))
                        .toList();
        TitleDetailsDto.WatchAvailability availability = new TitleDetailsDto.WatchAvailability(
                region,
                "JustWatch",
                regionalProviders == null ? null : regionalProviders.link(),
                mapProviders(regionalProviders == null ? null : regionalProviders.flatrate()),
                mapProviders(regionalProviders == null ? null : regionalProviders.free()),
                mapProviders(regionalProviders == null ? null : regionalProviders.ads()),
                mapProviders(regionalProviders == null ? null : regionalProviders.rent()),
                mapProviders(regionalProviders == null ? null : regionalProviders.buy()));

        return new TitleDetailsDto(
                details.id(),
                mediaType,
                details.title() != null ? details.title() : details.name(),
                details.originalTitle() != null ? details.originalTitle() : details.originalName(),
                details.overview(),
                details.tagline(),
                genres,
                details.posterPath(),
                details.backdropPath(),
                details.releaseDate(),
                details.firstAirDate(),
                details.runtime(),
                details.episodeRuntime() == null ? List.of() : details.episodeRuntime(),
                details.numberOfSeasons(),
                details.numberOfEpisodes(),
                details.status(),
                details.voteAverage(),
                details.voteCount(),
                cast,
                availability);
    }

    private List<TitleDetailsDto.Provider> mapProviders(List<TmdbProvider> providers) {
        if (providers == null) return List.of();
        return providers.stream()
                .map(provider -> new TitleDetailsDto.Provider(provider.providerId(), provider.providerName(),
                        provider.logoPath(), provider.displayPriority()))
                .toList();
    }

    private record TmdbTitleDetails(
            Long id,
            String title,
            String name,
            @JsonProperty("original_title") String originalTitle,
            @JsonProperty("original_name") String originalName,
            String overview,
            String tagline,
            List<TmdbGenre> genres,
            @JsonProperty("poster_path") String posterPath,
            @JsonProperty("backdrop_path") String backdropPath,
            @JsonProperty("release_date") String releaseDate,
            @JsonProperty("first_air_date") String firstAirDate,
            Integer runtime,
            @JsonProperty("episode_run_time") List<Integer> episodeRuntime,
            @JsonProperty("number_of_seasons") Integer numberOfSeasons,
            @JsonProperty("number_of_episodes") Integer numberOfEpisodes,
            String status,
            @JsonProperty("vote_average") Double voteAverage,
            @JsonProperty("vote_count") Integer voteCount,
            TmdbCredits credits) {}

    private record TmdbGenreResponse(List<TmdbGenre> genres) {}
    private record TmdbGenre(Long id, String name) {}
    private record TmdbCredits(List<TmdbCastMember> cast) {}
    private record TmdbCastMember(Long id, String name, String character,
                                  @JsonProperty("profile_path") String profilePath) {}
    private record TmdbWatchProviders(Map<String, ProviderRegion> results) {}
    private record ProviderRegion(String link, @JsonProperty("flatrate") List<TmdbProvider> flatrate,
                                  List<TmdbProvider> free, List<TmdbProvider> ads,
                                  List<TmdbProvider> rent, List<TmdbProvider> buy) {}
    private record TmdbProvider(@JsonProperty("provider_id") Long providerId,
                                @JsonProperty("provider_name") String providerName,
                                @JsonProperty("logo_path") String logoPath,
                                @JsonProperty("display_priority") Integer displayPriority) {}

    /**
     * Recupera filmes ou séries pelas palavras-chave de enredo do TMDB.
     *
     * @param keywords termos em inglês extraídos da descrição
     * @param mediaType tipo solicitado, ou multi para ambos
     * @param year ano opcional de lançamento ou estreia
     * @return candidatos encontrados no catálogo
     */
    @Cacheable(cacheNames = "tmdb-discovery",
            key = "(#keywords == null ? 'null' : #keywords.toString()) + '|' + (#mediaType == null ? '' : #mediaType.toLowerCase()) + '|' + (#year == null ? '' : #year)")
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
    @Cacheable(cacheNames = "tmdb-recommendations",
            key = "#id + '|' + (#mediaType == null ? '' : #mediaType.toLowerCase())")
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
