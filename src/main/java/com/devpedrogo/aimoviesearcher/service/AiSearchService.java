package com.devpedrogo.aimoviesearcher.service;

import com.devpedrogo.aimoviesearcher.dto.SearchParameters;
import com.devpedrogo.aimoviesearcher.dto.TmdbMediaDto;
import com.devpedrogo.aimoviesearcher.exception.AiProcessingException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class AiSearchService {

    private final ChatClient chatClient;

    /**
     * Inicializa o cliente usado para interpretar e avaliar buscas com IA.
     *
     * @param chatClientBuilder construtor do cliente de conversa
     */
    public AiSearchService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    /**
     * Interpreta a descrição e solicita títulos candidatos ao modelo.
     *
     * @param userPrompt título ou descrição fornecida pelo usuário
     * @return parâmetros de busca extraídos pela IA
     * @throws AiProcessingException quando a interpretação falha
     */
    public SearchParameters parseUserPrompt(String userPrompt) {
        return parseUserPrompt(userPrompt, List.of());
    }

    /**
     * Interpreta a descrição considerando títulos já avaliados e rejeitados.
     *
     * @param userPrompt título ou descrição fornecida pelo usuário
     * @param excludedTitles títulos que devem ser evitados na nova tentativa
     * @return parâmetros de busca extraídos pela IA
     * @throws AiProcessingException quando a interpretação falha
     */
    public SearchParameters parseUserPrompt(String userPrompt, List<String> excludedTitles) {
        try {
            String systemPrompt = """
                Identifique filmes ou séries a partir da descrição fornecida.
                Dê prioridade aos acontecimentos concretos, objetos e relações mencionados.
                Considere títulos internacionais e recentes. Pense também nos termos em inglês.
                Retorne até cinco títulos reais que contenham esses acontecimentos.
                Não inclua obras que compartilhem apenas gênero ou tema.
                Se o usuário fornecer um título explícito, inclua esse título.
                Se não conhecer uma obra compatível, retorne uma lista vazia.
                Informe year apenas se o usuário mencionar o ano de lançamento.
                Use mediaType movie para filme, tv para série e multi se não especificado.
                """;
            SearchParameters parameters = chatClient.prompt()
                    .system(systemPrompt)
                    .user(excludedTitles.isEmpty() ? userPrompt
                            : userPrompt + "\nTítulos já avaliados e rejeitados: " + excludedTitles
                            + ". Procure outras obras que contenham os acontecimentos descritos.")
                    .call()
                    .entity(SearchParameters.class);
            if (parameters == null) {
                throw new IllegalStateException("A IA retornou uma resposta vazia.");
            }
            return parameters;
        } catch (Exception e) {
            throw new AiProcessingException("Não foi possível interpretar a solicitação com a IA.", e);
        }
    }

    /**
     * Extrai termos em inglês para buscar pistas de enredo nas palavras-chave do TMDB.
     *
     * @param prompt descrição original da busca
     * @return até três termos de busca
     */
    public List<String> extractPlotKeywords(String prompt) {
        try {
            PlotKeywords result = chatClient.prompt()
                    .system("""
                        Extraia três conceitos de enredo em inglês para pesquisar no TMDB.
                        Use substantivos simples e termos comuns de catálogo, de preferência
                        uma palavra por conceito. Converta adjetivos em substantivos
                        (por exemplo, obsessive em obsession). Inclua objetos mencionados
                        e conceitos sobrenaturais quando a descrição os sugerir.
                        Evite inventar acontecimentos ou usar títulos de obras.
                        Retorne os termos na lista keywords.
                        """)
                    .user(prompt)
                    .call()
                    .entity(PlotKeywords.class);
            if (result == null || result.keywords() == null) return List.of();
            return result.keywords().stream()
                    .filter(term -> term != null && !term.isBlank())
                    .map(String::trim)
                    .distinct()
                    .limit(3)
                    .toList();
        } catch (Exception e) {
            throw new AiProcessingException("Não foi possível extrair as pistas da busca.", e);
        }
    }

    public record PlotKeywords(List<String> keywords) {}

    public record Candidate(int index, String title, String originalTitle, String overview, String date) {}

    public record Evaluation(int index, boolean matches, int score, String evidence) {}

    public record RankedCandidates(List<Evaluation> candidates) {}

    /**
     * Avalia as sinopses e ordena os candidatos pela correspondência com a busca.
     *
     * @param prompt descrição original da busca
     * @param media obras recuperadas do TMDB
     * @return candidatos com evidência suficiente, em ordem de pontuação
     * @throws AiProcessingException quando a avaliação falha
     */
    public List<TmdbMediaDto> rankCandidates(String prompt, List<TmdbMediaDto> media) {
        if (media.isEmpty()) {
            return List.of();
        }
        List<Candidate> candidates = java.util.stream.IntStream.range(0, media.size())
                .mapToObj(index -> {
                    TmdbMediaDto item = media.get(index);
                    return new Candidate(index, item.getDisplayTitle(), item.originalTitle(),
                            item.overview(), item.getDisplayDate());
                }).toList();
        try {
            RankedCandidates ranked = chatClient.prompt()
                    .system("""
                        Compare a descrição original com a sinopse de cada candidato.
                        Para cada candidato, informe index, matches, score e evidence.
                        Use score inteiro de 0 a 100.
                        90 a 100: título explicitamente solicitado ou enredo com pistas específicas compatíveis.
                        75 a 89: várias pistas importantes compatíveis.
                        60 a 74: ao menos uma pista específica compatível, sem contradições importantes.
                        0 a 59: apenas tema ou gênero semelhante, pistas insuficientes ou contradições.
                        Use matches false para pontuação abaixo de 60.
                        evidence deve ser uma citação literal da sinopse que sustente a correspondência.
                        Para uma busca por título explícito, use o título correspondente como evidence.
                        Não invente detalhes ausentes na sinopse. Se não houver evidência, use evidence vazio.
                        """)
                    .user("Search description: " + prompt
                            + "\nWhen the query is a franchise name, include sequels with the same base title, "
                            + "rank the exact title first, and exclude unrelated titles."
                            + "\nCandidates: " + candidates)
                    .call()
                    .entity(RankedCandidates.class);
            if (ranked == null || ranked.candidates() == null) {
                return List.of();
            }
            return selectRankedCandidates(prompt, media, ranked.candidates());
        } catch (Exception e) {
            throw new AiProcessingException("Não foi possível avaliar os candidatos com a IA.", e);
        }
    }

    /**
     * Valida as avaliações e ordena os candidatos pela pontuação.
     *
     * @param prompt descrição original
     * @param media candidatos na ordem enviada ao modelo
     * @param evaluations avaliações recebidas do modelo
     * @return obras aceitas, sem duplicatas
     */
    List<TmdbMediaDto> selectRankedCandidates(String prompt, List<TmdbMediaDto> media,
                                             List<Evaluation> evaluations) {
        return evaluations.stream()
                .filter(item -> item != null && item.matches() && item.score() >= 60 && item.score() <= 100
                        && item.index() >= 0 && item.index() < media.size())
                .filter(item -> hasEvidence(prompt, media.get(item.index()), item.evidence()))
                .sorted(java.util.Comparator.comparingInt(Evaluation::score).reversed()
                        .thenComparingInt(Evaluation::index))
                .map(item -> media.get(item.index()))
                .distinct()
                .toList();
    }

    private boolean hasEvidence(String prompt, TmdbMediaDto media, String evidence) {
        if (evidence == null || evidence.isBlank()) {
            return false;
        }
        String quote = evidence.strip().toLowerCase(Locale.ROOT);
        if (quote.length() >= 8 && containsQuote(media.overview(), quote)) {
            return true;
        }
        boolean isTitle = quote.equals(lower(media.title())) || quote.equals(lower(media.name()))
                || quote.equals(lower(media.originalTitle()));
        return isTitle && containsTitle(prompt, quote);
    }

    private boolean containsTitle(String prompt, String title) {
        String normalizedPrompt = normalize(prompt);
        String normalizedTitle = normalize(title);
        if (normalizedTitle.isEmpty()) return false;
        if ((" " + normalizedPrompt + " ").contains(" " + normalizedTitle + " ")) return true;

        String franchiseQuery = normalizedPrompt
                .replaceFirst("^(?:(?:filmes?|movies?|films?|series?|shows?)\\s+)+", "")
                .replaceFirst("^(?:(?:do|da|de|the|about|sobre)\\s+)+", "")
                .replaceFirst("\\s+(?:(?:do\\s+ano|ano|de)\\s+)?(?:18|19|20)[0-9]{2}$", "")
                .trim();
        return franchiseQuery.length() >= 3 && normalizedTitle.startsWith(franchiseQuery + " ");
    }

    private String normalize(String value) {
        if (value == null) return "";
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
    }

    private String lower(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private boolean containsQuote(String text, String quote) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(quote);
    }
}
