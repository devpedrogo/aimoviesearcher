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

    public record Candidate(int index, String title, String overview, String date) {}

    public record Evaluation(int index, boolean matches, String evidence) {}

    public record RankedCandidates(List<Evaluation> candidates) {}

    /**
     * Avalia os candidatos pela descrição original e ordena os que possuem evidência de correspondência.
     *
     * @param prompt descrição original da busca
     * @param media obras recuperadas do TMDB
     * @return candidatos aceitos pela avaliação, em ordem de relevância
     * @throws AiProcessingException quando a avaliação falha
     */
    public List<TmdbMediaDto> rankCandidates(String prompt, List<TmdbMediaDto> media) {
        if (media.isEmpty()) {
            return List.of();
        }
        List<Candidate> candidates = java.util.stream.IntStream.range(0, media.size())
                .mapToObj(index -> {
                    TmdbMediaDto item = media.get(index);
                    return new Candidate(index, item.getDisplayTitle(), item.overview(), item.getDisplayDate());
                }).toList();
        try {
            RankedCandidates ranked = chatClient.prompt()
                    .system("""
                        Compare cada candidato com os acontecimentos concretos descritos pelo usuário.
                        Ordene os candidatos do mais compatível ao menos compatível.
                        Para cada candidato, informe index, matches e evidence.
                        matches deve ser false quando o enredo for incompatível ou houver apenas
                        semelhança de gênero, tema ou relacionamento.
                        evidence deve ser uma citação literal do título ou da sinopse fornecida
                        que sustente a correspondência com uma pista específica da descrição.
                        Para uma busca por título explícito, o próprio título pode servir de evidência.
                        Se não houver evidência específica, use matches false e evidence vazio.
                        """)
                    .user("Descrição: " + prompt + "\nCandidatos: " + candidates)
                    .call()
                    .entity(RankedCandidates.class);
            if (ranked == null || ranked.candidates() == null) {
                return List.of();
            }
            return ranked.candidates().stream()
                    .filter(item -> item != null && item.matches()
                            && item.index() >= 0 && item.index() < media.size())
                    .filter(item -> hasEvidence(media.get(item.index()), item.evidence()))
                    .map(item -> media.get(item.index()))
                    .distinct()
                    .toList();
        } catch (Exception e) {
            throw new AiProcessingException("Não foi possível avaliar os candidatos com a IA.", e);
        }
    }

    /**
     * Verifica se a evidência fornecida pela IA aparece no título ou na sinopse.
     *
     * @param media obra avaliada
     * @param evidence trecho citado pela IA
     * @return true quando o trecho está presente na obra
     */
    private boolean hasEvidence(TmdbMediaDto media, String evidence) {
        if (evidence == null || evidence.isBlank()) {
            return false;
        }
        String quote = evidence.strip().toLowerCase(Locale.ROOT);
        return containsQuote(media.getDisplayTitle(), quote) || containsQuote(media.overview(), quote);
    }

    /**
     * Verifica se um trecho ocorre no texto, ignorando diferenças entre maiúsculas e minúsculas.
     *
     * @param text texto consultado
     * @param quote trecho procurado
     * @return true quando o texto contém o trecho
     */
    private boolean containsQuote(String text, String quote) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(quote);
    }
}
