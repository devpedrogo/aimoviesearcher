package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.SearchParameters;
import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.dto.TmdbSearchResponseDto;
import com.devpedrogo.aimoviesearcher.exception.AiProcessingException;
import org.springframework.cache.annotation.Cacheable;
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

    private static final int MAX_RESULTS_PER_TITLE_QUERY = 10;
    private static final int MAX_CANDIDATES_TO_RANK = 30;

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
     * Interpreta a busca, consulta candidatos e usa pesquisa direta se o Gemini falhar.
     *
     * @param prompt descrição ou título informado pelo usuário
     * @return resultados relevantes da pesquisa
     * @throws IllegalArgumentException quando a busca está vazia
     * @throws com.devpedrogo.aimoviesearcher.exception.TmdbApiException quando o TMDB falha
     */
    @Cacheable(cacheNames = "ai-search", key = "#prompt == null ? '' : #prompt.strip().toLowerCase()")
    public TmdbSearchResponseDto searchWithAi(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Informe uma descrição ou título para a busca.");
        }

        try {
            return searchWithAiAndFallback(prompt);
        } catch (AiProcessingException e) {
            return fallbackDirectSearch(prompt);
        }
    }

    private TmdbSearchResponseDto searchWithAiAndFallback(String prompt) {
        SearchParameters parameters = aiSearchService.parseUserPrompt(prompt);
        if (parameters == null) return response(List.of());

        String requestedType = requestedType(prompt, parameters.mediaType());
        String requestedYear = requestedYear(prompt, parameters.year());
        List<String> evaluatedTitles = new ArrayList<>();
        Map<String, TmdbMediaDto> matches = new LinkedHashMap<>();

        for (int attempt = 0; attempt < 2; attempt++) {
            Set<String> queries = new LinkedHashSet<>();
            if (parameters.candidateTitles() != null) {
                for (String title : parameters.candidateTitles()) {
                    if (title != null && !title.isBlank() && queries.size() < 5
                            && !evaluatedTitles.contains(title.trim())) {
                        queries.add(title.trim());
                    }
                }
            }

            evaluatedTitles.addAll(queries);
            for (String title : queries) {
                TmdbSearchResponseDto result = tmdbService.searchMulti(title, requestedYear, "pt-BR");
                if (result == null || result.results() == null) continue;

                List<TmdbMediaDto> candidates = result.results().stream()
                        .filter(media -> media != null && media.id() != null)
                        .filter(media -> matchesType(media.mediaType(), requestedType))
                        .filter(media -> matchesYear(media, requestedYear))
                        .toList();
                for (TmdbMediaDto candidate : candidates.stream()
                        .sorted(java.util.Comparator.comparingInt(media -> matchesTitle(media, title) ? 0 : 1))
                        .limit(MAX_RESULTS_PER_TITLE_QUERY)
                        .toList()) {
                    if (matches.size() >= MAX_CANDIDATES_TO_RANK) break;
                    matches.putIfAbsent(candidate.mediaType() + ":" + candidate.id(), candidate);
                }
            }

            List<TmdbMediaDto> ranked = aiSearchService.rankCandidates(prompt, List.copyOf(matches.values()));
            if (!ranked.isEmpty()) return response(ranked);
            if (attempt == 1 || evaluatedTitles.isEmpty()) {
                return searchByPlotKeywords(prompt, requestedType, requestedYear);
            }
            parameters = aiSearchService.parseUserPrompt(prompt, List.copyOf(evaluatedTitles));
            if (parameters == null) return response(List.of());
        }
        return response(List.of());
    }

    private TmdbSearchResponseDto fallbackDirectSearch(String prompt) {
        String type = requestedType(prompt, "multi");
        String year = requestedYear(prompt, null);
        TmdbSearchResponseDto fallback = tmdbService.searchMulti(prompt, year, "pt-BR");
        if (fallback == null || fallback.results() == null) return response(List.of());
        return response(fallback.results().stream()
                .filter(media -> media != null && matchesType(media.mediaType(), type))
                .filter(media -> matchesYear(media, year))
                .toList());
    }

    /**
     * Busca candidatos pelas pistas do enredo quando os títulos sugeridos falham.
     *
     * @param prompt descrição original
     * @param requestedType tipo solicitado na busca
     * @param requestedYear ano solicitado na busca
     * @return candidatos do catálogo aprovados pela avaliação
     */
    private TmdbSearchResponseDto searchByPlotKeywords(String prompt, String requestedType, String requestedYear) {
        List<String> keywords = aiSearchService.extractPlotKeywords(prompt);
        if (keywords == null || keywords.isEmpty()) return response(List.of());
        List<TmdbMediaDto> candidates = tmdbService.discoverByKeywords(
                keywords, requestedType, requestedYear);
        List<TmdbMediaDto> filtered = candidates.stream()
                .filter(media -> media != null && matchesType(media.mediaType(), requestedType))
                .filter(media -> matchesYear(media, requestedYear))
                .toList();
        return response(aiSearchService.rankCandidates(prompt, filtered));
    }

    /**
     * Identifica o tipo solicitado no texto ou usa o tipo inferido pela IA.
     */
    private String requestedType(String prompt, String inferred) {
        String text = " " + normalize(prompt) + " ";
        var types = java.util.regex.Pattern.compile("\\b(filme|filmes|movie|movies|film|films|serie|series|show|shows)\\b")
                .matcher(text);
        if (!types.find()) return normalizeType(inferred);
        String first = types.group();
        int firstEnd = types.end();
        if (types.find()) {
            String between = text.substring(firstEnd, types.start());
            // Quando os tipos aparecem ligados por "e" ou "ou", ambos são aceitos.
            if (between.matches(".*\\b(e|ou|and|or)\\b.*")) return "multi";
        }
        return first.matches("filme|filmes|movie|movies|film|films") ? "movie" : "tv";
    }

    /** Mantém apenas o tipo de mídia reconhecido pelo catálogo. */
    private String normalizeType(String type) {
        if ("movie".equalsIgnoreCase(type)) return "movie";
        if ("tv".equalsIgnoreCase(type)) return "tv";
        return "multi";
    }

    /**
     * Aceita o ano indicado na descrição e reconhece expressões explícitas de lançamento.
     */
    private String requestedYear(String prompt, String year) {
        if (year != null && year.matches("[0-9]{4}")
                && java.util.regex.Pattern.compile("(?<![0-9])" + year + "(?![0-9])")
                        .matcher(prompt).find()) {
            return year;
        }
        var matcher = java.util.regex.Pattern.compile(
                "\\b(?:ano|de|em|lancado|lancada|lancamento|released|from)\\s+(?:de\\s+)?((?:18|19|20)[0-9]{2})\\b")
                .matcher(normalize(prompt));
        return matcher.find() ? matcher.group(1) : null;
    }

    /** Verifica o ano de lançamento ou estreia da obra. */
    private boolean matchesYear(TmdbMediaDto media, String year) {
        if (year == null) return true;
        String date = media.getDisplayDate();
        return date != null && date.startsWith(year + "-");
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
