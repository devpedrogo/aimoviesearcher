package com.devpedrogo.aimoviesearcher.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Gênero de filme ou série retornado pelo TMDB")
public record GenreDto(
        @Schema(description = "Identificador do gênero no TMDB", example = "28")
        Long id,
        @Schema(description = "Nome localizado do gênero", example = "Ação")
        String name
) {}
