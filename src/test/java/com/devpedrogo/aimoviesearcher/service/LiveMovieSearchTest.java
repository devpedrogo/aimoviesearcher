package com.devpedrogo.aimoviesearcher.service;

import org.junit.jupiter.api.DisplayName;

import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.text.Normalizer;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_LIVE_SEARCH_TESTS", matches = "true")
class LiveMovieSearchTest {

    @Autowired
    private MovieOrchestratorService service;

    @Test
    @DisplayName("Encontra Obsession pela descrição do graveto")
    void findsObsessionFromStickDescription() {
        TmdbSearchResponseDto result = service.searchWithAi(
                "filme da namorada obsecada apos o amigo quebrar o graveto");
        var titles = result.results().stream()
                .map(item -> item.getDisplayTitle() + " / " + item.originalTitle())
                .map(title -> Normalizer.normalize(title, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT))
                .toList();
        assertFalse(titles.isEmpty(), "A busca nao retornou candidatos");
        assertTrue(titles.get(0).contains("obsession"), "Primeiro resultado inesperado: " + titles);
        assertTrue(titles.stream().noneMatch(title -> title.contains("midsommar")),
                "Midsommar apareceu para a descricao do graveto: " + titles);
    }
}
