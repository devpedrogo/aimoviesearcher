package com.devpedrogo.aimoviesearcher.exception;

import com.devpedrogo.aimoviesearcher.dto.ErrorResponseDto;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Converte falhas do Gemini em uma resposta padronizada de serviço externo.
     *
     * @param ex falha de processamento da IA
     * @return resposta HTTP 502 no formato comum de erro
     */
    @ExceptionHandler(AiProcessingException.class)
    public ResponseEntity<ErrorResponseDto> handleAiProcessingException(AiProcessingException ex) {
        return error(HttpStatus.BAD_GATEWAY, "Falha no serviço de IA",
                "Não foi possível processar a busca com a IA.");
    }

    /**
     * Converte falhas do TMDB em uma resposta padronizada de serviço externo.
     *
     * @param ex falha na comunicação com o catálogo
     * @return resposta HTTP 502 no formato comum de erro
     */
    @ExceptionHandler(TmdbApiException.class)
    public ResponseEntity<ErrorResponseDto> handleTmdbApiException(TmdbApiException ex) {
        return error(HttpStatus.BAD_GATEWAY, "Falha no TMDB",
                "Não foi possível consultar o catálogo de filmes e séries.");
    }

    @ExceptionHandler(TitleNotFoundException.class)
    public ResponseEntity<ErrorResponseDto> handleTitleNotFoundException(TitleNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "Título não encontrado", ex.getMessage());
    }

    /**
     * Trata parâmetros inválidos informados pelo cliente.
     *
     * @param ex erro de validação da requisição
     * @return resposta HTTP 400 no formato comum de erro
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponseDto> handleIllegalArgumentException(IllegalArgumentException ex) {
        return error(HttpStatus.BAD_REQUEST, "Requisição inválida", ex.getMessage());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponseDto> handleMissingParameter(MissingServletRequestParameterException ex) {
        return error(HttpStatus.BAD_REQUEST, "Requisição inválida",
                "O parâmetro '" + ex.getParameterName() + "' é obrigatório.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponseDto> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return error(HttpStatus.BAD_REQUEST, "Requisição inválida",
                "O valor informado para '" + ex.getName() + "' possui formato inválido.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseDto> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "Método não permitido",
                "O método HTTP utilizado não é aceito neste endpoint.");
    }

    /**
     * Evita expor detalhes internos e mantém o mesmo formato para falhas inesperadas.
     *
     * @param ex erro não tratado por um handler específico
     * @return resposta HTTP 500 genérica no formato comum de erro
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDto> handleGenericException(Exception ex) {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno",
                "Ocorreu um erro inesperado ao processar a requisição.");
    }

    private ResponseEntity<ErrorResponseDto> error(HttpStatus status, String title, String message) {
        ErrorResponseDto body = new ErrorResponseDto(status.value(), title, message);
        return ResponseEntity.status(status).body(body);
    }
}
