package com.devpedrogo.aimoviesearcher.service;

import org.junit.jupiter.api.DisplayName;

import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_LIVE_SEARCH_TESTS", matches = "true")
class LiveSearchDiagnosticsTest {

    @Autowired private AiSearchService ai;
    @Autowired private TmdbService tmdb;

    @Test
    @DisplayName("Prioriza Obsession ao comparar com Midsommar")
    void checksKnownTitleAndRanking() {
        String prompt = "filme da namorada obsecada apos o amigo quebrar o graveto";
        var candidates = new ArrayList<TmdbMediaDto>();
        for (String title : new String[] {"Obsession", "Midsommar"}) {
            var result = tmdb.searchMulti(title, null, "pt-BR");
            result.results().stream()
                    .filter(item -> "movie".equals(item.mediaType()) && title.equalsIgnoreCase(item.originalTitle()))
                    .findFirst().ifPresent(candidates::add);
        }
        System.out.println("KNOWN_CANDIDATES=" + candidates.stream()
                .map(item -> item.originalTitle() + " / " + item.id() + " / " + item.overview()).toList());
        var ranked = ai.rankCandidates(prompt, candidates).stream()
                .map(TmdbMediaDto::originalTitle).toList();
        System.out.println("KNOWN_RANKED=" + ranked);
        assertEquals(List.of("Obsession"), ranked);
    }
    @Test
    @DisplayName("Exibe candidatos recuperados pelas pistas do enredo")
    void showsPlotKeywordCandidates() {
        String prompt = "filme da namorada obsecada apos o amigo quebrar o graveto";
        var keywords = ai.extractPlotKeywords(prompt);
        var candidates = tmdb.discoverByKeywords(keywords, "movie", null);
        System.out.println("PLOT_KEYWORDS=" + keywords);
        System.out.println("PLOT_CANDIDATES=" + candidates.stream()
                .map(item -> item.getDisplayTitle() + " / " + item.originalTitle()).toList());
        System.out.println("PLOT_RANKED=" + ai.rankCandidates(prompt, candidates).stream()
                .map(item -> item.getDisplayTitle()).toList());
    }
    @Test
    @DisplayName("Exibe os candidatos de cada etapa da busca real")
    void showsCandidateStages() {
        String prompt = "filme da namorada obsecada apos o amigo quebrar o graveto";
        var parameters = ai.parseUserPrompt(prompt);
        System.out.println("SEARCH_PARAMETERS=" + parameters);
        var candidates = new ArrayList<TmdbMediaDto>();
        if (parameters.candidateTitles() != null) {
            for (String title : parameters.candidateTitles().stream().limit(5).toList()) {
                if (title == null || title.isBlank()) continue;
                var result = tmdb.searchMulti(title, parameters.year(), "pt-BR");
                System.out.println("TMDB_QUERY=" + title + " RESULTS=" + result.results().stream()
                        .limit(5).map(item -> item.getDisplayTitle() + " / " + item.originalTitle()
                                + " / " + item.mediaType() + " / " + item.id()).toList());
                result.results().stream().filter(item -> "movie".equals(item.mediaType()) || "tv".equals(item.mediaType()))
                        .findFirst().ifPresent(candidates::add);
            }
        }
        System.out.println("RANKED=" + ai.rankCandidates(prompt, candidates).stream()
                .map(item -> item.getDisplayTitle() + " / " + item.originalTitle()).toList());
    }
}
