package tn.fss.blockwave.server;

import tn.fss.blockwave.common.Config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Flux de prix : prix reel CoinGecko (API externe) toutes les 30 s si disponible,
 * sinon marche aleatoire. Chaque prix est publie sur le Topic JMS "prixBtc".
 */
public class PriceFeed implements Runnable {
    private final ServerContext ctx;
    private final TradingServiceImpl trading;
    private final Random rnd = new Random();
    private double price = 64_800.0;

    public PriceFeed(ServerContext ctx, TradingServiceImpl trading) { this.ctx = ctx; this.trading = trading; }

    @Override public void run() {
        boolean useApi = Boolean.parseBoolean(Config.get("feed.coingecko"));
        long lastApi = 0;
        while (true) {
            try {
                if (useApi && System.currentTimeMillis() - lastApi > 30_000) {
                    lastApi = System.currentTimeMillis();
                    double real = fetchCoinGecko();
                    if (real > 0) price = real;
                }
                price *= 1 + (rnd.nextDouble() - 0.5) * 0.004;           // petite variation de +/- 0.2 %
                trading.onPrice(price);
                ctx.bus.send("prixBtc", String.format(java.util.Locale.US, "%.2f", price), null);
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                System.err.println("[prix] " + e.getMessage());
                try { Thread.sleep(2000); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private double fetchCoinGecko() {
        try {
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd"))
                    .timeout(Duration.ofSeconds(4)).GET().build();
            String body = http.send(req, HttpResponse.BodyHandlers.ofString()).body();
            Matcher m = Pattern.compile("\"usd\":\\s*([0-9.]+)").matcher(body);
            return m.find() ? Double.parseDouble(m.group(1)) : -1;
        } catch (Exception e) {
            return -1;   // pas d'internet : on reste en simulation
        }
    }
}
