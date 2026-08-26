package com.stockmarket.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockmarket.model.StockHistory;
import com.stockmarket.model.StockQuote;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class AlphaVantageService {

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;

    // Cache local para simular fluctuación continua de precios
    private final Map<String, BigDecimal> lastPriceCache = new HashMap<>();
    private final Random random = new Random();

    public AlphaVantageService(
            WebClient.Builder webClientBuilder,
            ObjectMapper objectMapper,
            @Value("${alphavantage.api.url}") String apiUrl,
            @Value("${alphavantage.api.key}") String apiKey) {
        this.webClient = webClientBuilder.baseUrl(apiUrl).build();
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;

        // Semillas iniciales para stocks por defecto por si falla la API (o excede
        // límite)
        lastPriceCache.put("AAPL", new BigDecimal("175.50"));
        lastPriceCache.put("TSLA", new BigDecimal("240.20"));
        lastPriceCache.put("GOOGL", new BigDecimal("135.80"));
        lastPriceCache.put("MSFT", new BigDecimal("330.10"));
    }

    /**
     * Obtiene la cotización actual de una acción. Si la API falla o excede el
     * límite de peticiones (Rate Limit),
     * genera un dato de simulación basado en el último precio registrado.
     */
    public Mono<StockQuote> getStockQuote(String symbol) {
        String upperSymbol = symbol.toUpperCase();
        return webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/query")
                        .queryParam("function", "GLOBAL_QUOTE")
                        .queryParam("symbol", upperSymbol)
                        .queryParam("apikey", apiKey)
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .map(responseJson -> parseQuoteResponse(upperSymbol, responseJson))
                .onErrorResume(throwable -> {
                    System.err.println("Error llamando a Alpha Vantage GLOBAL_QUOTE para " + upperSymbol + ": "
                            + throwable.getMessage());
                    return Mono.just(generateMockQuote(upperSymbol));
                });
    }

    /**
     * Obtiene el historial en tiempo real de una acción (últimos puntos para el
     * gráfico de líneas).
     * Si la API falla o excede el límite de llamadas, genera un historial simulado
     * consistente.
     */
    public Mono<List<StockHistory>> getStockHistory(String symbol) {
        String upperSymbol = symbol.toUpperCase();
        return webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/query")
                        .queryParam("function", "TIME_SERIES_INTRADAY")
                        .queryParam("symbol", upperSymbol)
                        .queryParam("interval", "5min")
                        .queryParam("apikey", apiKey)
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .map(responseJson -> parseHistoryResponse(upperSymbol, responseJson))
                .onErrorResume(throwable -> {
                    System.err.println("Error llamando a Alpha Vantage TIME_SERIES_INTRADAY para " + upperSymbol + ": "
                            + throwable.getMessage());
                    return Mono.just(generateMockHistory(upperSymbol));
                });
    }

    /**
     * Busca acciones por palabra clave. Si falla, retorna una lista simulada
     * basándose en la coincidencia.
     */
    public Mono<List<Map<String, String>>> searchStocks(String keywords) {
        if (keywords == null || keywords.trim().isEmpty()) {
            return Mono.just(Collections.emptyList());
        }
        return webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/query")
                        .queryParam("function", "SYMBOL_SEARCH")
                        .queryParam("keywords", keywords)
                        .queryParam("apikey", apiKey)
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .map(this::parseSearchResponse)
                .onErrorResume(throwable -> {
                    System.err.println("Error llamando a Alpha Vantage SYMBOL_SEARCH para " + keywords + ": "
                            + throwable.getMessage());
                    return Mono.just(generateMockSearchResults(keywords));
                });
    }

    private StockQuote parseQuoteResponse(String symbol, String json) {
        try {
            JsonNode root = objectMapper.readTree(json);

            // Si la API devuelve un mensaje de límite de llamadas ("Note" o "Information")
            if (root.has("Note") || root.has("Information")) {
                System.out.println("Límite de solicitudes de Alpha Vantage alcanzado. Usando simulación.");
                return generateMockQuote(symbol);
            }

            JsonNode quote = root.get("Global Quote");
            if (quote == null || quote.isEmpty()) {
                return generateMockQuote(symbol);
            }

            BigDecimal price = new BigDecimal(quote.get("05. price").asText());
            BigDecimal change = new BigDecimal(quote.get("09. change").asText());
            String changePercent = quote.get("10. change percent").asText();

            lastPriceCache.put(symbol, price); // Actualizamos caché

            return new StockQuote(symbol, price, change, changePercent);
        } catch (Exception e) {
            System.err.println("Error parseando respuesta de Alpha Vantage Quote: " + e.getMessage());
            return generateMockQuote(symbol);
        }
    }

    private List<StockHistory> parseHistoryResponse(String symbol, String json) {
        try {
            JsonNode root = objectMapper.readTree(json);

            if (root.has("Note") || root.has("Information")) {
                return generateMockHistory(symbol);
            }

            // Buscar la clave dinámica de la serie de tiempo de 5min
            String timeSeriesKey = null;
            Iterator<String> fieldNames = root.fieldNames();
            while (fieldNames.hasNext()) {
                String fieldName = fieldNames.next();
                if (fieldName.contains("Time Series")) {
                    timeSeriesKey = fieldName;
                    break;
                }
            }

            if (timeSeriesKey == null) {
                return generateMockHistory(symbol);
            }

            JsonNode timeSeries = root.get(timeSeriesKey);
            List<StockHistory> historyList = new ArrayList<>();
            Iterator<Map.Entry<String, JsonNode>> fields = timeSeries.fields();

            // Limitamos a los últimos 20 registros
            int count = 0;
            while (fields.hasNext() && count < 20) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String timeStr = entry.getKey();
                JsonNode stats = entry.getValue();

                // Alpha Vantage datetime format: "yyyy-MM-dd HH:mm:ss"
                LocalDateTime time = LocalDateTime.parse(timeStr.replace(" ", "T"));
                BigDecimal closePrice = new BigDecimal(stats.get("4. close").asText());

                historyList.add(new StockHistory(time, closePrice));
                count++;
            }

            // Invertir lista para orden cronológico ascendente (para el gráfico)
            Collections.reverse(historyList);
            return historyList;
        } catch (Exception e) {
            System.err.println("Error parseando respuesta de Alpha Vantage History: " + e.getMessage());
            return generateMockHistory(symbol);
        }
    }

    private List<Map<String, String>> parseSearchResponse(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            if (root.has("Note") || root.has("Information")) {
                return Collections.emptyList();
            }
            JsonNode bestMatches = root.get("bestMatches");
            if (bestMatches == null || !bestMatches.isArray()) {
                return Collections.emptyList();
            }

            List<Map<String, String>> results = new ArrayList<>();
            for (JsonNode match : bestMatches) {
                Map<String, String> item = new HashMap<>();
                item.put("symbol", match.get("1. symbol").asText());
                item.put("name", match.get("2. name").asText());
                results.add(item);
            }
            return results;
        } catch (Exception e) {
            System.err.println("Error parseando búsqueda de Alpha Vantage: " + e.getMessage());
            return Collections.emptyList();
        }
    }

    // ==========================================
    // MOCK GENERATION FOR ROBUST OFFLINE SETUP
    // ==========================================

    private StockQuote generateMockQuote(String symbol) {
        BigDecimal basePrice = lastPriceCache.computeIfAbsent(symbol,
                s -> BigDecimal.valueOf(50 + random.nextDouble() * 200).setScale(2, RoundingMode.HALF_UP));

        // Fluctuar el precio +- 1.5%
        double pct = (random.nextDouble() * 3.0 - 1.5) / 100.0;
        BigDecimal change = basePrice.multiply(BigDecimal.valueOf(pct)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal newPrice = basePrice.add(change).setScale(2, RoundingMode.HALF_UP);

        if (newPrice.compareTo(BigDecimal.ZERO) <= 0) {
            newPrice = BigDecimal.ONE;
        }

        lastPriceCache.put(symbol, newPrice);

        BigDecimal pctVal = change.divide(basePrice, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100));
        String changePercent = String.format(Locale.US, "%.2f%%", pctVal.doubleValue());
        if (change.compareTo(BigDecimal.ZERO) >= 0) {
            changePercent = "+" + changePercent;
        }

        return new StockQuote(symbol, newPrice, change, changePercent);
    }

    private List<StockHistory> generateMockHistory(String symbol) {
        List<StockHistory> history = new ArrayList<>();
        BigDecimal currentPrice = lastPriceCache.getOrDefault(symbol, BigDecimal.valueOf(150.00));
        LocalDateTime now = LocalDateTime.now();

        // Generar 15 puntos históricos hacia atrás
        for (int i = 15; i >= 0; i--) {
            double pct = (random.nextDouble() * 2.0 - 1.0) / 100.0; // +-1%
            BigDecimal delta = currentPrice.multiply(BigDecimal.valueOf(pct)).setScale(2, RoundingMode.HALF_UP);
            currentPrice = currentPrice.subtract(delta);
            if (currentPrice.compareTo(BigDecimal.ZERO) <= 0) {
                currentPrice = BigDecimal.ONE;
            }
            history.add(new StockHistory(now.minusMinutes(5L * i), currentPrice));
        }
        return history;
    }

    private List<Map<String, String>> generateMockSearchResults(String keywords) {
        List<Map<String, String>> results = new ArrayList<>();
        String keyUpper = keywords.toUpperCase();

        List<Map<String, String>> candidates = Arrays.asList(
                Map.of("symbol", "AAPL", "name", "Apple Inc."),
                Map.of("symbol", "TSLA", "name", "Tesla Inc."),
                Map.of("symbol", "GOOGL", "name", "Alphabet Inc."),
                Map.of("symbol", "MSFT", "name", "Microsoft Corporation"),
                Map.of("symbol", "AMZN", "name", "Amazon.com Inc."),
                Map.of("symbol", "NFLX", "name", "Netflix Inc."),
                Map.of("symbol", "NVDA", "name", "NVIDIA Corporation"),
                Map.of("symbol", "META", "name", "Meta Platforms Inc."));

        for (Map<String, String> cand : candidates) {
            if (cand.get("symbol").contains(keyUpper) || cand.get("name").toUpperCase().contains(keyUpper)) {
                results.add(cand);
            }
        }
        return results;
    }
}
