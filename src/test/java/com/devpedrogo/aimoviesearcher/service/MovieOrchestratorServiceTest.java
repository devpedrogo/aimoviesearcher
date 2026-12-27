package com.devpedrogo.aimoviesearcher.service;

import org.junit.jupiter.api.DisplayName;

import com.devpedrogo.aimoviesearcher.dto.SearchParameters;
import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.exception.AiProcessingException;
import com.devpedrogo.aimoviesearcher.exception.TmdbApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovieOrchestratorServiceTest {

    private AiSearchService ai;
    private TmdbService tmdb;
    private MovieOrchestratorService service;

    @BeforeEach
    void setUp() {
        ai = mock(AiSearchService.class);
        tmdb = mock(TmdbService.class);
        service = new MovieOrchestratorService(ai, tmdb);
    }

    @Test
    @DisplayName("Retorna apenas os candidatos aceitos pela avaliação")
    void returnsOnlyCandidatesAcceptedByRanking() {
        String prompt = "filme da namorada obsecada apos o amigo quebrar o graveto";
        TmdbMediaDto midsommar = movie(530385L, "Midsommar", "Um casal visita um festival na Suecia.");
        TmdbMediaDto obsession = movie(1L, "Obsession", "Um desejo transforma uma amiga em uma pessoa obsessiva.");
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Midsommar", "Obsession"), null, "movie"));
        when(tmdb.searchMulti("Midsommar", null, "pt-BR")).thenReturn(response(midsommar));
        when(tmdb.searchMulti("Obsession", null, "pt-BR")).thenReturn(response(obsession));
        when(ai.rankCandidates(prompt, List.of(midsommar, obsession))).thenReturn(List.of(obsession));

        TmdbSearchResponseDto result = service.searchWithAi(prompt);

        assertEquals(List.of(obsession), result.results());
        assertEquals(1, result.totalResults());
        verify(tmdb, never()).getRecommendations(anyLong(), anyString());
    }

    @Test
    @DisplayName("Mantém continuações retornadas pelo TMDB ao buscar uma franquia")
    void keepsSequelsWhenSearchingByFranchiseTitle() {
        String prompt = "filme homem aranha";
        TmdbMediaDto spiderMan = movie(1L, "Homem-Aranha", "Peter Parker protege Nova York.");
        TmdbMediaDto spiderManTwo = movie(2L, "Homem-Aranha 2", "Peter Parker enfrenta um novo inimigo.");
        TmdbMediaDto noWayHome = movie(3L, "Homem-Aranha: Sem Volta Para Casa", "Peter Parker encara as consequências.");
        List<TmdbMediaDto> candidates = List.of(spiderMan, spiderManTwo, noWayHome);
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Homem-Aranha"), null, "movie"));
        when(tmdb.searchMulti("Homem-Aranha", null, "pt-BR"))
                .thenReturn(response(spiderMan, spiderManTwo, noWayHome));
        when(ai.rankCandidates(prompt, candidates)).thenReturn(candidates);

        assertEquals(candidates, service.searchWithAi(prompt).results());
        verify(ai).rankCandidates(prompt, candidates);
    }

    @Test
    @DisplayName("Remove duplicatas por tipo e ID e respeita o tipo solicitado")
    void deduplicatesByMediaTypeAndIdAndRespectsRequestedType() {
        TmdbMediaDto movie = movie(7L, "Alien", "Sinopse");
        TmdbMediaDto duplicate = movie(7L, "Alien", "Outra sinopse");
        TmdbMediaDto series = new TmdbMediaDto(7L, null, "Alien", null, "tv", "Serie", null, null, "2020-01-01", null);
        when(ai.parseUserPrompt("filme Alien")).thenReturn(new SearchParameters(List.of("Alien", "Alien alternativo"), null, "movie"));
        when(tmdb.searchMulti("Alien", null, "pt-BR")).thenReturn(response(series, movie));
        when(tmdb.searchMulti("Alien alternativo", null, "pt-BR")).thenReturn(response(duplicate));
        when(ai.rankCandidates("filme Alien", List.of(movie))).thenReturn(List.of(movie));

        assertEquals(List.of(movie), service.searchWithAi("filme Alien").results());
        verify(ai).rankCandidates("filme Alien", List.of(movie));
    }

    @Test
    @DisplayName("Retorna lista vazia quando a IA não sugere títulos")
    void returnsEmptyWhenNoTitlesAreSuggested() {
        when(ai.parseUserPrompt("descricao desconhecida")).thenReturn(new SearchParameters(List.of(), null, "multi"));
        assertTrue(service.searchWithAi("descricao desconhecida").results().isEmpty());
        verifyNoInteractions(tmdb);
    }

    @Test
    @DisplayName("Retorna lista vazia quando todos os candidatos são rejeitados")
    void returnsEmptyWhenRankingRejectsEveryCandidate() {
        TmdbMediaDto unrelated = movie(530385L, "Midsommar", "Um festival na Suecia.");
        when(ai.parseUserPrompt("graveto")).thenReturn(new SearchParameters(List.of("Midsommar"), null, "movie"));
        when(tmdb.searchMulti("Midsommar", null, "pt-BR")).thenReturn(response(unrelated));
        when(ai.rankCandidates("graveto", List.of(unrelated))).thenReturn(List.of());
        assertTrue(service.searchWithAi("graveto").results().isEmpty());
    }

    @Test
    @DisplayName("Busca pelo texto original quando a interpretação falha")
    void fallsBackToTextSearchWhenParsingFails() {
        when(ai.parseUserPrompt("Alien")).thenThrow(new AiProcessingException("falha", new RuntimeException()));
        TmdbSearchResponseDto expected = response(movie(7L, "Alien", "Sinopse"));
        when(tmdb.searchMulti("Alien", null, "pt-BR")).thenReturn(expected);
        assertEquals(expected, service.searchWithAi("Alien"));
    }

    @Test
    @DisplayName("Tenta novos títulos quando os candidatos iniciais são rejeitados")
    void retriesWhenAllInitialCandidatesAreRejected() {
        String prompt = "filme do graveto";
        TmdbMediaDto midsommar = movie(530385L, "Midsommar", "Festival na Suecia.");
        TmdbMediaDto obsession = movie(1339713L, "Obsession", "Um brinquedo realiza desejos.");
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Midsommar"), null, "movie"));
        when(tmdb.searchMulti("Midsommar", null, "pt-BR")).thenReturn(response(midsommar));
        when(ai.rankCandidates(prompt, List.of(midsommar))).thenReturn(List.of());
        when(ai.parseUserPrompt(prompt, List.of("Midsommar")))
                .thenReturn(new SearchParameters(List.of("Obsession"), null, "movie"));
        when(tmdb.searchMulti("Obsession", null, "pt-BR")).thenReturn(response(obsession));
        when(ai.rankCandidates(prompt, List.of(midsommar, obsession))).thenReturn(List.of(obsession));

        assertEquals(List.of(obsession), service.searchWithAi(prompt).results());
    }
    @Test
    @DisplayName("Rejeita uma busca com texto vazio")
    void rejectsBlankPrompt() {
        assertThrows(IllegalArgumentException.class, () -> service.searchWithAi("  "));
        verifyNoInteractions(ai, tmdb);
    }

    @Test
    @DisplayName("Recupera candidatos pelas pistas quando os títulos são rejeitados")
    void searchesByPlotKeywordsWhenTitlesAreRejected() {
        String prompt = "filme sobre uma pessoa obcecada";
        TmdbMediaDto unrelated = movie(530385L, "Midsommar", "Festival na Suecia.");
        TmdbMediaDto matching = movie(1339713L, "Obsession", "Um desejo muda uma relação.");
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Midsommar"), null, "movie"));
        when(tmdb.searchMulti("Midsommar", null, "pt-BR")).thenReturn(response(unrelated));
        when(ai.parseUserPrompt(prompt, List.of("Midsommar")))
                .thenReturn(new SearchParameters(List.of(), null, "movie"));
        when(ai.rankCandidates(prompt, List.of(unrelated))).thenReturn(List.of());
        when(ai.extractPlotKeywords(prompt)).thenReturn(List.of("obsession"));
        when(tmdb.discoverByKeywords(List.of("obsession"), "movie", null)).thenReturn(List.of(matching));
        when(ai.rankCandidates(prompt, List.of(matching))).thenReturn(List.of(matching));

        assertEquals(List.of(matching), service.searchWithAi(prompt).results());
    }
    @Test
    @DisplayName("Usa busca textual quando a interpretação do Gemini falha")
    void fallsBackWhenGeminiParsingFails() {
        String prompt = "filme Arrival";
        TmdbMediaDto movie = movie(11L, "Arrival", "Uma linguista encontra visitantes.");
        TmdbMediaDto series = new TmdbMediaDto(12L, null, "Arrival", null, "tv", "Série", null, null, "2020-01-01", null);
        TmdbSearchResponseDto fallback = response(movie, series);
        when(ai.parseUserPrompt(prompt)).thenThrow(new AiProcessingException("falha", new RuntimeException()));
        when(tmdb.searchMulti(prompt, null, "pt-BR")).thenReturn(fallback);

        assertEquals(List.of(movie), service.searchWithAi(prompt).results());
    }

    @Test
    @DisplayName("Usa busca textual quando a avaliação do Gemini falha")
    void fallsBackWhenGeminiRankingFails() {
        String prompt = "filme Arrival";
        TmdbMediaDto candidate = movie(11L, "Arrival", "Uma linguista encontra visitantes.");
        TmdbSearchResponseDto fallback = response(candidate);
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Arrival"), null, "movie"));
        when(tmdb.searchMulti("Arrival", null, "pt-BR")).thenReturn(response(candidate));
        when(ai.rankCandidates(prompt, List.of(candidate)))
                .thenThrow(new AiProcessingException("falha", new RuntimeException()));
        when(tmdb.searchMulti(prompt, null, "pt-BR")).thenReturn(fallback);

        assertEquals(fallback, service.searchWithAi(prompt));
    }

    @Test
    @DisplayName("Propaga a falha do TMDB para o handler padronizado")
    void propagatesTmdbFailure() {
        String prompt = "filme Arrival";
        TmdbApiException failure = new TmdbApiException("TMDB indisponível");
        when(ai.parseUserPrompt(prompt)).thenReturn(new SearchParameters(List.of("Arrival"), null, "movie"));
        when(tmdb.searchMulti("Arrival", null, "pt-BR")).thenThrow(failure);

        assertSame(failure, assertThrows(TmdbApiException.class, () -> service.searchWithAi(prompt)));
    }
    private static TmdbMediaDto movie(Long id, String title, String overview) {
        return new TmdbMediaDto(id, title, null, title, "movie", overview, null, "2025-01-01", null, null);
    }

    private static TmdbSearchResponseDto response(TmdbMediaDto... items) {
        return new TmdbSearchResponseDto(1, List.of(items), 1, items.length);
    }
}
