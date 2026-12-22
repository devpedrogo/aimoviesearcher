package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.SearchParameters;
import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.exception.AiProcessingException;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class MovieOrchestratorService {

    private final AiSearchService aiSearchService;
    private final TmdbService tmdbService;

    /**
     * Inicializa a coordenação entre a interpretação por IA e as consultas ao TMDB.
     *
     * @param aiSearchService serviço de interpretação e avaliação dos candidatos
     * @param tmdbService serviço de consulta ao catálogo
     */
    public MovieOrchestratorService(AiSearchService aiSearchService, TmdbService tmdbService) {
        this.aiSearchService = aiSearchService;
        this.tmdbService = tmdbService;
    }

    /**
     * Busca candidatos no catálogo a partir da descrição, avalia a relevância e tenta novas hipóteses quando necessário.
     *
     * @param prompt título ou descrição da obra procurada
     * @return resultados avaliados ou a busca direta quando a interpretação por IA falha
     * @throws IllegalArgumentException quando a descrição está vazia
     */
    public TmdbSearchResponseDto searchWithAi(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Informe uma descrição ou título para a busca.");
        }

        SearchParameters parameters;
        try {
            parameters = aiSearchService.parseUserPrompt(prompt);
        } catch (AiProcessingException e) {
            return tmdbService.searchMulti(prompt, null, "pt-BR");
        }

        List<String> evaluatedTitles = new ArrayList<>();
        Map<String, TmdbMediaDto> matches = new LinkedHashMap<>();
        for (int attempt = 0; attempt < 2; attempt++) {
            if (parameters == null) return response(List.of());
            if (parameters.candidateTitles() != null) {
                Set<String> queries = new LinkedHashSet<>();
                for (String title : parameters.candidateTitles()) {
                    if (title != null && !title.isBlank() && queries.size() < 5
                            && !evaluatedTitles.contains(title.trim())) {
                        queries.add(title.trim());
                    }
                }
                evaluatedTitles.addAll(queries);
                for (String title : queries) {
                    TmdbSearchResponseDto result = tmdbService.searchMulti(title, parameters.year(), "pt-BR");
                    if (result == null || result.results() == null) {
                        continue;
                    }
                    String requestedType = parameters.mediaType();
                    List<TmdbMediaDto> candidates = result.results().stream()
                            .filter(media -> media != null && media.id() != null)
                            .filter(media -> matchesType(media.mediaType(), requestedType))
                            .toList();
                    TmdbMediaDto match = candidates.stream()
                            .filter(media -> matchesTitle(media, title))
                            .findFirst()
                            .orElse(candidates.isEmpty() ? null : candidates.get(0));
                    if (match != null) {
                        matches.putIfAbsent(match.mediaType() + ":" + match.id(), match);
                    }
                }
            }

            List<TmdbMediaDto> ranked = aiSearchService.rankCandidates(prompt, List.copyOf(matches.values()));
            if (!ranked.isEmpty()) {
                return response(ranked);
            }
            if (attempt == 1 || evaluatedTitles.isEmpty()) {
                return searchByPlotKeywords(prompt, parameters);
            }
            try {
                parameters = aiSearchService.parseUserPrompt(prompt, List.copyOf(evaluatedTitles));
            } catch (AiProcessingException e) {
                return response(List.of());
            }
        }
        return response(List.of());
    }

    /**
     * Busca candidatos pelas pistas do enredo quando os títulos sugeridos falham.
     *
     * @param prompt descrição original
     * @param parameters filtros identificados na solicitação
     * @return candidatos do catálogo aprovados pela avaliação
     */
    private TmdbSearchResponseDto searchByPlotKeywords(String prompt, SearchParameters parameters) {
        try {
            List<String> keywords = aiSearchService.extractPlotKeywords(prompt);
            if (keywords == null || keywords.isEmpty()) return response(List.of());
            List<TmdbMediaDto> candidates = tmdbService.discoverByKeywords(
                    keywords, parameters.mediaType(), parameters.year());
            return response(aiSearchService.rankCandidates(prompt, candidates));
        } catch (AiProcessingException e) {
            return response(List.of());
        }
    }
    /**
     * Verifica se o tipo da obra corresponde ao tipo solicitado.
     *
     * @param actual tipo informado pelo TMDB
     * @param requested tipo solicitado na busca
     * @return true para filmes ou séries compatíveis com a solicitação
     */
    private boolean matchesType(String actual, String requested) {
        if (!"movie".equals(actual) && !"tv".equals(actual)) {
            return false;
        }
        if ("movie".equalsIgnoreCase(requested) || "tv".equalsIgnoreCase(requested)) {
            return actual.equalsIgnoreCase(requested);
        }
        return true;
    }

    /**
     * Compara o título procurado com os títulos disponíveis na obra após normalização.
     *
     * @param media obra retornada pelo catálogo
     * @param title título sugerido para a busca
     * @return true quando algum título corresponde
     */
    private boolean matchesTitle(TmdbMediaDto media, String title) {
        String normalized = normalize(title);
        return normalized.equals(normalize(media.title()))
                || normalized.equals(normalize(media.name()))
                || normalized.equals(normalize(media.originalTitle()));
    }

    /**
     * Remove acentos e pontuação e padroniza as letras para comparar títulos.
     *
     * @param value texto a normalizar
     * @return texto normalizado ou vazio quando o valor é nulo
     */
    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
    }

    /**
     * Monta a resposta da busca com a quantidade de candidatos retornados.
     *
     * @param results obras selecionadas
     * @return resposta com os resultados e os totais da busca
     */
    private TmdbSearchResponseDto response(List<TmdbMediaDto> results) {
        return new TmdbSearchResponseDto(1, results, results.isEmpty() ? 0 : 1, results.size());
    }
}
