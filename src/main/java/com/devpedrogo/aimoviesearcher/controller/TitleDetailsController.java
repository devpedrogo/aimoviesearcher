package com.devpedrogo.aimoviesearcher.controller;

import com.devpedrogo.aimoviesearcher.dto.ErrorResponseDto;
import com.devpedrogo.aimoviesearcher.dto.TitleDetailsDto;
import com.devpedrogo.aimoviesearcher.service.TmdbService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/titles")
@Tag(name = "Títulos", description = "Detalhes e disponibilidade de filmes e séries")
public class TitleDetailsController {

    private final TmdbService tmdbService;

    public TitleDetailsController(TmdbService tmdbService) {
        this.tmdbService = tmdbService;
    }

    @GetMapping("/{type}/{id}")
    @Operation(summary = "Consulta detalhes de um título",
            description = "Retorna dados adicionais, elenco e plataformas de disponibilidade para a região informada. Os dados de disponibilidade são fornecidos pelo JustWatch via TMDB.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Detalhes encontrados",
                    content = @Content(schema = @Schema(implementation = TitleDetailsDto.class))),
            @ApiResponse(responseCode = "400", description = "Tipo, identificador ou região inválidos",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "404", description = "Título não encontrado",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "502", description = "Falha ao consultar o TMDB",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    public ResponseEntity<TitleDetailsDto> getTitleDetails(
            @Parameter(description = "Tipo da mídia", example = "movie") @PathVariable String type,
            @Parameter(description = "Identificador do título no TMDB", example = "27205") @PathVariable Long id,
            @Parameter(description = "País para consultar disponibilidade (ISO 3166-1)", example = "BR")
            @RequestParam(defaultValue = "BR") String region) {
        return ResponseEntity.ok(tmdbService.getTitleDetails(type, id, region));
    }
}
