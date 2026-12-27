package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.SearchParameters;
import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.exception.AiProcessingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SearchRelevanceTest {

    private AiSearchService ranking;

    @BeforeEach
    void setUp() {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(mock(ChatClient.class));
        ranking = new AiSearchService(builder);
    }

    @Test
    @DisplayName("Ordena por pontuação e descarta avaliações fracas ou inválidas")
    void sortsAndFiltersScores() {
        var first = movie(1L, "Primeiro", "Uma viagem espacial começa.");
        var second = movie(2L, "Segundo", "Uma viagem espacial termina.");
        var third = movie(3L, "Terceiro", "Uma viagem espacial falha.");
        var evaluations = List.of(
                new AiSearchService.Evaluation(0, true, 60, "viagem espacial"),
                new AiSearchService.Evaluation(1, true, 95, "viagem espacial"),
                new AiSearchService.Evaluation(2, true, 59, "viagem espacial"),
                new AiSearchService.Evaluation(2, true, 101, "viagem espacial"),
                new AiSearchService.Evaluation(99, true, 90, "viagem espacial"));

        assertEquals(List.of(second, first), ranking.selectRankedCandidates(
                "filmes sobre viagem espacial", List.of(first, second, third), evaluations));
    }

    @Test
    @DisplayName("Exige evidência na sinopse ou título mencionado na busca")
    void requiresGroundedEvidence() {
        var alien = movie(1L, "Alien", "Uma tripulação recebe um sinal.");
        var evaluations = List.of(
                new AiSearchService.Evaluation(0, true, 95, "trecho inventado"),
                new AiSearchService.Evaluation(0, false, 95, "Uma tripulação"),
                new AiSearchService.Evaluation(0, true, 80, "Alien"));

        assertTrue(ranking.selectRankedCandidates("filme sobre um sinal", List.of(alien), evaluations).isEmpty());
        assertEquals(List.of(alien), ranking.selectRankedCandidates("filme Alien", List.of(alien), evaluations));
    }

    @Test
    @DisplayName("Aceita continuações quando a busca usa o nome-base da franquia")
    void acceptsFranchiseSequelsForExplicitFranchiseSearch() {
        var frozen = movie(1L, "Frozen", "Duas irmãs vivem uma aventura.");
        var sequel = movie(2L, "Frozen II", "Anna e Elsa partem em uma nova jornada.");
        var evaluations = List.of(
                new AiSearchService.Evaluation(0, true, 100, "Frozen"),
                new AiSearchService.Evaluation(1, true, 90, "Frozen II"));

        assertEquals(List.of(frozen, sequel), ranking.selectRankedCandidates(
                "filme Frozen", List.of(frozen, sequel), evaluations));
    }

    @Test
    @DisplayName("Desempata pontuações pela ordem original e remove repetições")
    void preservesInputOrderForTies() {
        var first = movie(1L, "A", "Uma viagem espacial começa.");
        var second = movie(2L, "B", "Uma viagem espacial termina.");
        var evaluations = List.of(
                new AiSearchService.Evaluation(1, true, 80, "viagem espacial"),
                new AiSearchService.Evaluation(0, true, 80, "viagem espacial"),
                new AiSearchService.Evaluation(0, true, 80, "viagem espacial"));

        assertEquals(List.of(first, second), ranking.selectRankedCandidates(
                "viagem espacial", List.of(first, second), evaluations));
    }

    @Test
    @DisplayName("Filtra tipo e ano antes de avaliar os títulos")
    void filtersTitleCandidatesByTypeAndYear() {
        var ai = mock(AiSearchService.class);
        var tmdb = mock(TmdbService.class);
        var service = new MovieOrchestratorService(ai, tmdb);
        String prompt = "filme Alien de 2014";
        var correct = new TmdbMediaDto(1L, "Alien", null, null, "movie", "Sinopse", null, "2014-05-01", null, null);
        var wrongYear = movie(2L, "Alien", "Sinopse");
        var series = new TmdbMediaDto(3L, null, "Alien", null, "tv", "Sinopse", null, null, "2014-01-01", null);
        var unknownDate = new TmdbMediaDto(4L, "Alien", null, null, "movie", "Sinopse", null, null, null, null);
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Alien"), "2014", "movie"));
        when(tmdb.searchMulti("Alien", "2014", "pt-BR")).thenReturn(
                new TmdbSearchResponseDto(1, List.of(series, wrongYear, unknownDate, correct), 1, 4));
        when(ai.rankCandidates(prompt, List.of(correct))).thenReturn(List.of(correct));

        assertEquals(List.of(correct), service.searchWithAi(prompt).results());
        verify(ai).rankCandidates(prompt, List.of(correct));
    }

    @Test
    @DisplayName("Mantém filtros ao recuperar candidatos por palavras-chave")
    void filtersKeywordCandidates() {
        var ai = mock(AiSearchService.class);
        var tmdb = mock(TmdbService.class);
        var service = new MovieOrchestratorService(ai, tmdb);
        String prompt = "série de 2020 sobre viagem espacial";
        var correct = new TmdbMediaDto(1L, null, "Série", null, "tv", "Viagem espacial", null, null, "2020-01-01", null);
        var wrongType = movie(2L, "Filme", "Viagem espacial");
        var wrongYear = new TmdbMediaDto(3L, null, "Outra", null, "tv", "Viagem espacial", null, null, "2021-01-01", null);
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of(), null, "multi"));
        when(ai.extractPlotKeywords(prompt)).thenReturn(List.of("space travel"));
        when(tmdb.discoverByKeywords(List.of("space travel"), "tv", "2020"))
                .thenReturn(List.of(wrongType, wrongYear, correct));
        when(ai.rankCandidates(prompt, List.of(correct))).thenReturn(List.of(correct));

        assertEquals(List.of(correct), service.searchWithAi(prompt).results());
        verify(ai).rankCandidates(prompt, List.of(correct));
    }

    @Test
    @DisplayName("Respeita tipo e ano na busca direta quando a IA falha")
    void filtersTextFallback() {
        var ai = mock(AiSearchService.class);
        var tmdb = mock(TmdbService.class);
        var service = new MovieOrchestratorService(ai, tmdb);
        String prompt = "filme de 2014";
        var correct = new TmdbMediaDto(1L, "Filme", null, null, "movie", "Sinopse", null, "2014-01-01", null, null);
        var series = new TmdbMediaDto(2L, null, "Série", null, "tv", "Sinopse", null, null, "2014-01-01", null);
        when(ai.parseUserPrompt(prompt)).thenThrow(new AiProcessingException("falha", new RuntimeException()));
        when(tmdb.searchMulti(prompt, "2014", "pt-BR")).thenReturn(
                new TmdbSearchResponseDto(1, List.of(series, correct), 1, 2));

        assertEquals(List.of(correct), service.searchWithAi(prompt).results());
    }

    private static TmdbMediaDto movie(Long id, String title, String overview) {
        return new TmdbMediaDto(id, title, null, title, "movie", overview, null, "2025-01-01", null, null);
    }
}
