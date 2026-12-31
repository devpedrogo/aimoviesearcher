# AI Movie Searcher API

API REST para pesquisar filmes e séries no TMDB por título ou descrição em linguagem natural. A busca com IA usa o Gemini para interpretar a descrição e ordenar os candidatos; quando a IA falha, tenta uma busca textual direta no TMDB.

## Requisitos

- Java 21 para executar localmente.
- Docker com Docker Compose (opcional, para executar em contêiner).
- Chave da API Gemini e token Bearer do TMDB.

Credenciais: [Google AI Studio](https://aistudio.google.com/app/apikey) e [TMDB API](https://developer.themoviedb.org/docs/getting-started).

## Configuração

Copie `.env.example` para `.env` e preencha os valores:

```dotenv
GEMINI_API_KEY=sua_chave_gemini
TMDB_BEARER_TOKEN=seu_token_bearer_tmdb
PORT=8080
```

`GEMINI_API_KEY` autentica o modelo `gemini-3.1-flash-lite`. `TMDB_BEARER_TOKEN` deve ser o token de leitura da API v4 do TMDB, usado como Bearer token. `PORT` define a porta publicada pelo Docker e, na execução local, a porta do servidor; o padrão é `8080`.

Não versione o arquivo `.env` nem compartilhe suas credenciais.

## Executar localmente

Com Java 21 instalado, exporte as variáveis no terminal e inicie a aplicação.

No Linux/macOS:

```bash
export GEMINI_API_KEY="sua_chave_gemini"
export TMDB_BEARER_TOKEN="seu_token_bearer_tmdb"
./mvnw spring-boot:run
```

No PowerShell:

```powershell
$env:GEMINI_API_KEY = "sua_chave_gemini"
$env:TMDB_BEARER_TOKEN = "seu_token_bearer_tmdb"
./mvnw.cmd spring-boot:run
```

O Spring Boot não carrega o arquivo `.env` automaticamente fora do Docker Compose.

A API ficará disponível em `http://localhost:8080` (ou na porta definida em `PORT`).

## Cache

A API usa Caffeine em memória, dentro do processo, sem Redis ou outro serviço externo. Buscas com IA expiram após 5 minutos; gêneros ficam em cache por 24 horas; resultados de busca e descoberta, após 15 minutos; detalhes, após 1 hora. Cada cache também tem limite de entradas para controlar o uso de memória.

No Render, o cache pertence a cada instância e é perdido quando a instância reinicia ou um novo deploy é feito. Se houver mais de uma instância, cada uma mantém seu próprio cache.

## Executar com Docker Compose

Com Docker em execução e `.env` preenchido:

```bash
docker compose up --build
```

Para encerrar:

```bash
docker compose down
```

O Compose publica a porta indicada por `PORT` no host e encaminha para a porta `8080` do contêiner. A aplicação exige as duas credenciais; o Compose informa qual variável está faltando antes de iniciar.

## Endpoints

### Busca por texto

```http
GET /api/search/normal?query=Interestelar&year=2014
```

`query` é obrigatório. `year` é opcional e, quando informado, deve conter quatro dígitos.

### Busca com IA

```http
GET /api/search/ai?prompt=filme%20sobre%20sonhos%20dentro%20de%20sonhos
```

`prompt` é obrigatório. A API retorna os candidatos de filmes e séries mais compatíveis com a descrição. Se a interpretação ou avaliação do Gemini falhar, tenta pesquisar o texto original diretamente no TMDB.

### Detalhes e onde assistir

```http
GET /api/titles/movie/27205?region=BR
```

Use o `media_type` e o `id` de um item retornado pela busca. O tipo aceita `movie` ou `tv`; `region` é opcional e usa `BR` como padrão. A resposta inclui dados adicionais, gêneros, elenco principal, duração/temporadas e provedores separados em assinatura, gratuito, anúncios, aluguel e compra. A disponibilidade pode não existir para alguns títulos ou regiões. Os dados de disponibilidade são fornecidos pelo JustWatch via TMDB; a interface deve atribuir a fonte como JustWatch. O link retornado direciona para a página de disponibilidade do TMDB e não garante um link direto de reprodução.

### Gêneros

```http
GET /api/genres?type=movie
GET /api/genres?type=tv
```

Retorna uma lista de objetos `{ "id", "name" }` localizada em português brasileiro. Os IDs são específicos do catálogo de filmes ou séries; use o `type` correspondente ao solicitar a descoberta.

### Descoberta e filtros

```http
GET /api/discover?type=movie
GET /api/discover?type=tv&genreId=10765&page=2
```

`type` é obrigatório (`movie` ou `tv`). `genreId` é opcional; sem ele, a API retorna títulos populares para preencher a tela inicial. `page` é opcional, começa em `1` e aceita valores de `1` a `500`. A resposta usa o mesmo formato de paginação da busca e informa `media_type` em cada item.

### Resposta de sucesso

Os endpoints de busca e descoberta retornam um objeto de paginação com `page`, `results`, `total_pages` e `total_results`. Cada resultado pode incluir título/nome, tipo de mídia (`movie` ou `tv`), sinopse, data e nota:

```json
{
  "page": 1,
  "results": [
    {
      "id": 157336,
      "title": "Interestelar",
      "name": null,
      "original_title": "Interstellar",
      "media_type": "movie",
      "overview": "Uma equipe viaja além desta galáxia para descobrir se a humanidade tem futuro entre as estrelas.",
      "poster_path": "/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg",
      "release_date": "2014-11-05",
      "first_air_date": null,
      "vote_average": 8.4,
      "displayTitle": "Interestelar",
      "displayDate": "2014-11-05"
    }
  ],
  "total_pages": 1,
  "total_results": 1
}
```

### Erros

Erros usam o formato `{ "status", "error", "message", "timestamp" }`.

| HTTP | Significado |
| --- | --- |
| `400` | Parâmetro ausente ou inválido, ou busca vazia. |
| `502` | Falha ao consultar o TMDB. A busca com IA tenta fallback textual quando o Gemini falha. |
| `500` | Erro inesperado no servidor. |

## Swagger / OpenAPI

Com a aplicação em execução, abra [Swagger UI](http://localhost:8080/swagger-ui.html). O documento OpenAPI está em [JSON](http://localhost:8080/v3/api-docs).

## Testes

Execute os testes automatizados sem chamadas a serviços externos:

```bash
./mvnw test
```

Os testes de busca ao vivo ficam desativados por padrão. Para ativá-los, configure `GEMINI_API_KEY` e `TMDB_BEARER_TOKEN` e defina `RUN_LIVE_SEARCH_TESTS=true` no ambiente do processo de teste. Esses testes consomem as APIs externas e podem depender de rede, credenciais e disponibilidade dos serviços.
