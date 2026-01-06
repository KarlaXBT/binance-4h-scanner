import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class BinanceFuturesSwingScanner {

    // ===== Candidate =====
    public static class SwingCandidate {
        String symbol;
        double lastPrice;
        double impulseMovePct;
        double consolidationRangePct;
        double locationScore;
        double volume24h;

        public SwingCandidate(String symbol,
                              double lastPrice,
                              double impulseMovePct,
                              double consolidationRangePct,
                              double locationScore,
                              double volume24h) {
            this.symbol = symbol;
            this.lastPrice = lastPrice;
            this.impulseMovePct = impulseMovePct;
            this.consolidationRangePct = consolidationRangePct;
            this.locationScore = locationScore;
            this.volume24h = volume24h;
        }
    }

    // ===== Fetch helpers =====
    public static JSONArray fetchKlines(String symbol, String interval, int limit)
            throws Exception {
        String url = String.format(
                "https://fapi.binance.com/fapi/v1/klines?symbol=%s&interval=%s&limit=%d",
                symbol, interval, limit);
        BufferedReader br = new BufferedReader(
                new InputStreamReader(new URL(url).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONArray(sb.toString());
    }

    public static JSONObject fetchJson(String urlStr) throws Exception {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(new URL(urlStr).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONObject(sb.toString());
    }

    public static List<String> fetchSymbols() throws Exception {
        JSONObject info = fetchJson("https://fapi.binance.com/fapi/v1/exchangeInfo");
        JSONArray symbols = info.getJSONArray("symbols");
        List<String> list = new ArrayList<>();
        for (int i = 0; i < symbols.length(); i++) {
            JSONObject s = symbols.getJSONObject(i);
            if ("USDT".equals(s.getString("quoteAsset"))
                    && "TRADING".equals(s.getString("status"))
                    && "PERPETUAL".equals(s.getString("contractType"))) {
                list.add(s.getString("symbol"));
            }
        }
        return list;
    }

    // ===== 24h Volume =====
    public static double fetch24hQuoteVolume(String symbol) throws Exception {
        String url = String.format(
                "https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=%s",
                symbol);
        JSONObject obj = fetchJson(url);
        return obj.getDouble("quoteVolume");
    }

    // ===== Core logic =====
    public static SwingCandidate processSymbol(String symbol,
                                               double min24hVolume) {
        try {
            // ----- 24h volume filter FIRST -----
            double volume24h = fetch24hQuoteVolume(symbol);
            if (volume24h < min24hVolume) return null;

            int impulseCandles = 12;
            int consolidationCandles = 6;
            int totalNeeded = impulseCandles + consolidationCandles;

            JSONArray klines = fetchKlines(symbol, "4h", totalNeeded);
            if (klines.length() < totalNeeded) return null;

            // ----- Impulse -----
            int bullish = 0;
            double impulseLow = Double.MAX_VALUE;
            double impulseHigh = Double.MIN_VALUE;

            for (int i = 0; i < impulseCandles; i++) {
                JSONArray k = klines.getJSONArray(i);
                double open = k.getDouble(1);
                double close = k.getDouble(4);
                double high = k.getDouble(2);
                double low = k.getDouble(3);

                if (close > open) bullish++;
                impulseHigh = Math.max(impulseHigh, high);
                impulseLow = Math.min(impulseLow, low);
            }

            if (bullish / (double) impulseCandles < 0.6) return null;

            double impulseMovePct =
                    (impulseHigh - impulseLow) / impulseLow * 100;
            if (impulseMovePct < 5) return null;

            // ----- Consolidation -----
            double consHigh = Double.MIN_VALUE;
            double consLow = Double.MAX_VALUE;

            for (int i = impulseCandles; i < totalNeeded; i++) {
                JSONArray k = klines.getJSONArray(i);
                consHigh = Math.max(consHigh, k.getDouble(2));
                consLow = Math.min(consLow, k.getDouble(3));
            }

            double consolidationRangePct =
                    (consHigh - consLow) / impulseHigh * 100;
            if (consolidationRangePct > impulseMovePct * 0.6) return null;

            // ----- Location filter -----
            double consMid = (consHigh + consLow) / 2.0;
            double locationScore =
                    (consMid - impulseLow) / (impulseHigh - impulseLow);

            if (locationScore < 0.65) return null;

            double lastPrice =
                    klines.getJSONArray(totalNeeded - 1).getDouble(4);

            return new SwingCandidate(
                    symbol,
                    lastPrice,
                    impulseMovePct,
                    consolidationRangePct,
                    locationScore,
                    volume24h
            );

        } catch (Exception e) {
            return null;
        }
    }

    // ===== Main =====
    public static void main(String[] args) throws Exception {

        // ===== USER SETTINGS =====
        double min24hVolume = 30_000_000; // <-- CHANGE THIS FREELY (USDT)

        List<String> symbols = fetchSymbols();
        List<SwingCandidate> results =
                Collections.synchronizedList(new ArrayList<>());

        ExecutorService pool = Executors.newFixedThreadPool(12);
        for (String s : symbols) {
            pool.submit(() -> {
                SwingCandidate c = processSymbol(s, min24hVolume);
                if (c != null) results.add(c);
            });
        }
        pool.shutdown();
        pool.awaitTermination(2, TimeUnit.MINUTES);

        results.sort(Comparator.comparingDouble(c -> -c.locationScore));

        try (PrintWriter pw = new PrintWriter("binance_4h_location_volume.csv")) {
            pw.println("Symbol,LastPrice,ImpulseMove%,ConsolidationRange%,LocationScore,Volume24h");
            for (SwingCandidate c : results) {
                pw.printf("%s,%.6f,%.2f,%.2f,%.2f,%.0f%n",
                        c.symbol,
                        c.lastPrice,
                        c.impulseMovePct,
                        c.consolidationRangePct,
                        c.locationScore,
                        c.volume24h);
            }
        }

        System.out.println("Scan complete. Results: " + results.size());
    }
}
