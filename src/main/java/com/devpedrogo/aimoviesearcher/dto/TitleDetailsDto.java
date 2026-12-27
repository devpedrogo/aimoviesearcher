package com.devpedrogo.aimoviesearcher.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Detalhes de um filme ou série e suas opções de disponibilidade")
public record TitleDetailsDto(
        @Schema(description = "Identificador no TMDB", example = "27205")
        Long id,
        @JsonProperty("media_type")
        @Schema(description = "Tipo de mídia", example = "movie")
        String mediaType,
        @Schema(description = "Título ou nome localizado", example = "A Origem")
        String title,
        @JsonProperty("original_title")
        @Schema(description = "Título original", example = "Inception")
        String originalTitle,
        @Schema(description = "Sinopse")
        String overview,
        @Schema(description = "Frase de divulgação")
        String tagline,
        @Schema(description = "Gêneros")
        List<Genre> genres,
        @JsonProperty("poster_path")
        String posterPath,
        @JsonProperty("backdrop_path")
        String backdropPath,
        @JsonProperty("release_date")
        String releaseDate,
        @JsonProperty("first_air_date")
        String firstAirDate,
        @JsonProperty("runtime_minutes")
        @Schema(description = "Duração do filme em minutos")
        Integer runtimeMinutes,
        @JsonProperty("episode_runtime_minutes")
        @Schema(description = "Durações de episódio disponíveis, em minutos")
        List<Integer> episodeRuntimeMinutes,
        @JsonProperty("number_of_seasons")
        Integer numberOfSeasons,
        @JsonProperty("number_of_episodes")
        Integer numberOfEpisodes,
        String status,
        @JsonProperty("vote_average")
        Double voteAverage,
        @JsonProperty("vote_count")
        Integer voteCount,
        @Schema(description = "Elenco principal, limitado aos dez primeiros nomes retornados pelo TMDB")
        List<CastMember> cast,
        @JsonProperty("watch_availability")
        WatchAvailability watchAvailability
) {
    @Schema(description = "Gênero do título")
    public record Genre(Long id, String name) {}

    @Schema(description = "Pessoa do elenco")
    public record CastMember(
            Long id,
            String name,
            String character,
            @JsonProperty("profile_path") String profilePath
    ) {}

    @Schema(description = "Disponibilidade por país e modalidade")
    public record WatchAvailability(
            @Schema(description = "País consultado, código ISO 3166-1", example = "BR")
            String region,
            @Schema(description = "Origem dos dados de disponibilidade", example = "JustWatch")
            String source,
            String link,
            List<Provider> subscription,
            List<Provider> free,
            List<Provider> ads,
            List<Provider> rent,
            List<Provider> buy
    ) {}

    @Schema(description = "Plataforma que oferece o título")
    public record Provider(
            @JsonProperty("provider_id") Long id,
            @JsonProperty("provider_name") String name,
            @JsonProperty("logo_path") String logoPath,
            @JsonProperty("display_priority") Integer displayPriority
    ) {}
}
