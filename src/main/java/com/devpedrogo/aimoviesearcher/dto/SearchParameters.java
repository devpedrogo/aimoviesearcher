package com.devpedrogo.aimoviesearcher.dto;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

public record SearchParameters(
    @JsonPropertyDescription("Até cinco títulos reais de filmes ou séries que correspondam à solicitação, em ordem de probabilidade.")
    List<String> candidateTitles,

    @JsonPropertyDescription("Ano de lançamento explicitamente solicitado, no formato YYYY, ou nulo.")
    String year,

    @JsonPropertyDescription("Tipo solicitado: movie, tv ou multi quando não especificado.")
    String mediaType
) {}
