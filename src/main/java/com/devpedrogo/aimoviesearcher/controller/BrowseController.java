package com.devpedrogo.aimoviesearcher.controller;

import com.devpedrogo.aimoviesearcher.dto.ErrorResponseDto;
import com.devpedrogo.aimoviesearcher.dto.GenreDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.service.TmdbService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Navegação", description = "Exploração de filmes e séries por gênero")
public class BrowseController {

    private final TmdbService tmdbService;

    public BrowseController(TmdbService tmdbService) {
        this.tmdbService = tmdbService;
    }

    @GetMapping("/genres")
    @Operation(summary = "Lista gêneros de filmes ou séries")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Gêneros disponíveis",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = GenreDto.class)))),
            @ApiResponse(responseCode = "400", description = "Tipo inválido",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "502", description = "Falha ao consultar o TMDB",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    public ResponseEntity<List<GenreDto>> getGenres(
            @Parameter(description = "Tipo de mídia", example = "movie")
            @RequestParam String type) {
        return ResponseEntity.ok(tmdbService.getGenres(type));
    }

    @GetMapping("/discover")
    @Operation(summary = "Explora filmes ou séries por gênero",
            description = "Sem gênero, retorna os títulos mais populares para preencher a tela inicial.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Títulos encontrados",
                    content = @Content(schema = @Schema(implementation = TmdbSearchResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Tipo, gênero ou página inválidos",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
            @ApiResponse(responseCode = "502", description = "Falha ao consultar o TMDB",
                    content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    public ResponseEntity<TmdbSearchResponseDto> discover(
            @Parameter(description = "Tipo de mídia", example = "movie")
            @RequestParam String type,
            @Parameter(description = "ID opcional de gênero obtido em /api/genres", example = "28")
            @RequestParam(required = false) Long genreId,
            @Parameter(description = "Página entre 1 e 500", example = "1")
            @RequestParam(defaultValue = "1") Integer page) {
        return ResponseEntity.ok(tmdbService.discover(type, genreId, page));
    }
}
