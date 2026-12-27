package com.devpedrogo.aimoviesearcher.exception;

import com.devpedrogo.aimoviesearcher.dto.ErrorResponseDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MissingServletRequestParameterException;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("Padroniza falhas do Gemini como erro de gateway")
    void mapsAiFailuresToBadGateway() {
        var response = handler.handleAiProcessingException(
                new AiProcessingException("detalhe interno", new RuntimeException()));
        assertEquals(HttpStatus.BAD_GATEWAY, response.getStatusCode());
        assertErrorBody(response.getBody(), 502, "Falha no serviço de IA");
        assertFalse(response.getBody().message().contains("detalhe interno"));
    }

    @Test
    @DisplayName("Padroniza falhas do TMDB como erro de gateway")
    void mapsTmdbFailuresToBadGateway() {
        var response = handler.handleTmdbApiException(new TmdbApiException("erro"));
        assertEquals(HttpStatus.BAD_GATEWAY, response.getStatusCode());
        assertErrorBody(response.getBody(), 502, "Falha no TMDB");
    }

    @Test
    @DisplayName("Retorna erro 404 padronizado quando o título não existe")
    void mapsMissingTitleToNotFound() {
        var response = handler.handleTitleNotFoundException(new TitleNotFoundException("Título não encontrado", null));
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertErrorBody(response.getBody(), 404, "Título não encontrado");
    }

    @Test
    @DisplayName("Retorna erro 400 para argumentos inválidos")
    void mapsInvalidArgumentsToBadRequest() {
        var response = handler.handleIllegalArgumentException(new IllegalArgumentException("query vazia"));
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertErrorBody(response.getBody(), 400, "Requisição inválida");
    }

    @Test
    @DisplayName("Retorna erro 400 padronizado para parâmetro ausente")
    void mapsMissingParametersToBadRequest() throws Exception {
        var exception = new MissingServletRequestParameterException("query", "String");
        var response = handler.handleMissingParameter(exception);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertErrorBody(response.getBody(), 400, "Requisição inválida");
        assertTrue(response.getBody().message().contains("query"));
    }

    @Test
    @DisplayName("Oculta detalhes de erros internos inesperados")
    void hidesUnexpectedExceptionDetails() {
        var response = handler.handleGenericException(new RuntimeException("internal secret"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertErrorBody(response.getBody(), 500, "Erro interno");
        assertFalse(response.getBody().message().contains("internal secret"));
    }

    private void assertErrorBody(ErrorResponseDto body, int status, String error) {
        assertNotNull(body);
        assertEquals(status, body.status());
        assertEquals(error, body.error());
        assertNotNull(body.message());
        assertNotNull(body.timestamp());
    }
}
