package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.exception.TmdbApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TmdbServiceValidationTest {

    private final WebClient client = mock(WebClient.class);
    private final TmdbService service = new TmdbService(client);

    @Test
    @DisplayName("Rejeita query nula ou vazia antes de chamar o TMDB")
    void rejectsBlankQuery() {
        assertThrows(IllegalArgumentException.class, () -> service.searchMulti("  ", null, "pt-BR"));
        assertThrows(IllegalArgumentException.class, () -> service.searchMulti(null, null, "pt-BR"));
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("Rejeita ano com formato inválido antes de chamar o TMDB")
    void rejectsInvalidYear() {
        assertThrows(IllegalArgumentException.class, () -> service.searchMulti("Alien", "20x4", "pt-BR"));
        verifyNoInteractions(client);
    }
}
