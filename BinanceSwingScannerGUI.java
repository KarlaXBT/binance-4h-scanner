import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.PrintWriter;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.*;
import java.net.*;
import java.io.*;
import org.json.*;

public class BinanceSwingScannerGUI extends JFrame {

    // ===== GUI components =====
    private JComboBox<String> intervalBox;
    private JTextField impulseField, consField, volumeField, minImpulseField, maxConsField, minLocField;
    private JButton scanButton, exportButton;
    private JTable resultsTable;
    private DefaultTableModel tableModel;
    private JProgressBar progressBar;

    // ===== Data =====
    private List<SwingCandidate> results = Collections.synchronizedList(new ArrayList<>());

    // ===== Constructor =====
    public BinanceSwingScannerGUI() {
        setTitle("Binance Futures Swing Scanner");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1100, 650);
        setLocationRelativeTo(null); // center window
        setLayout(new BorderLayout(5, 5));

        Font labelFont = new Font("SansSerif", Font.PLAIN, 13);

        // ===== Top settings panel =====
        JPanel topPanel = new JPanel();
        topPanel.setLayout(new BoxLayout(topPanel, BoxLayout.Y_AXIS));

        // Row 1: Interval + Candles + Volume
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        intervalBox = new JComboBox<>(new String[]{"1h", "4h", "1d"});
        impulseField = new JTextField("12", 4);
        consField = new JTextField("6", 4);
        volumeField = new JTextField("50000000", 10);

        row1.add(new JLabel("Interval:")); row1.add(intervalBox);
        row1.add(new JLabel("Impulse candles:")); row1.add(impulseField);
        row1.add(new JLabel("Consolidation candles:")); row1.add(consField);
        row1.add(new JLabel("Min 24h Volume:")); row1.add(volumeField);

        // Row 2: Filters + Buttons
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        minImpulseField = new JTextField("8", 4);
        maxConsField = new JTextField("0.6", 4);
        minLocField = new JTextField("0.65", 4);

        scanButton = new JButton("Scan");
        scanButton.setPreferredSize(new Dimension(100, 30));
        exportButton = new JButton("Export CSV");
        exportButton.setPreferredSize(new Dimension(120, 30));

        row2.add(new JLabel("Min Impulse %:")); row2.add(minImpulseField);
        row2.add(new JLabel("Max Cons Ratio:")); row2.add(maxConsField);
        row2.add(new JLabel("Min Location:")); row2.add(minLocField);
        row2.add(scanButton); row2.add(exportButton);

        topPanel.add(row1);
        topPanel.add(row2);
        add(topPanel, BorderLayout.NORTH);

        // ===== Table for results =====
        String[] columns = {"Symbol", "LastPrice", "Impulse%", "Consolidation%", "LocationScore", "Volume24h"};
        tableModel = new DefaultTableModel(columns, 0);
        resultsTable = new JTable(tableModel);
        resultsTable.setFont(new Font("Monospaced", Font.PLAIN, 12));
        resultsTable.setRowHeight(22);
        resultsTable.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 13));
        add(new JScrollPane(resultsTable), BorderLayout.CENTER);

        // ===== Progress bar =====
        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        add(progressBar, BorderLayout.SOUTH);

        // ===== Button actions =====
        scanButton.addActionListener(e -> startScan());
        exportButton.addActionListener(e -> exportCSV());

        setVisible(true);
    }

    // ===== Start scanning with multithreading =====
    private void startScan() {
        scanButton.setEnabled(false);
        tableModel.setRowCount(0);
        results.clear();

        String interval = (String) intervalBox.getSelectedItem();
        int impulseCandles = Integer.parseInt(impulseField.getText());
        int consCandles = Integer.parseInt(consField.getText());
        double minVolume = Double.parseDouble(volumeField.getText());
        double minImpulsePct = Double.parseDouble(minImpulseField.getText());
        double maxConsRatio = Double.parseDouble(maxConsField.getText());
        double minLocation = Double.parseDouble(minLocField.getText());

        SwingWorker<Void, SwingCandidate> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                List<String> symbols = fetchSymbols();
                int totalSymbols = symbols.size();

                ExecutorService pool = Executors.newFixedThreadPool(12); // 12 threads
                CountDownLatch latch = new CountDownLatch(totalSymbols);

                for (String s : symbols) {
                    pool.submit(() -> {
                        try {
                            SwingCandidate c = processSymbol(s, interval, impulseCandles, consCandles, minVolume,
                                    minImpulsePct, maxConsRatio, minLocation);
                            if (c != null) {
                                results.add(c);
                                publish(c); // send to process() for GUI update
                            }
                        } finally {
                            latch.countDown();
                        }
                    });
                }

                latch.await();
                pool.shutdown();
                return null;
            }

            @Override
            protected void process(List<SwingCandidate> chunks) {
                for (SwingCandidate c : chunks) {
                    tableModel.addRow(new Object[]{
                            c.symbol,
                            c.lastPrice,
                            String.format("%.2f", c.impulseMovePct),
                            String.format("%.2f", c.consolidationRangePct),
                            String.format("%.2f", c.locationScore),
                            String.format("%.0f", c.volume24h)
                    });
                }
                progressBar.setString("Found " + results.size() + " candidates so far...");
            }

            @Override
            protected void done() {
                scanButton.setEnabled(true);
                progressBar.setString("Scan complete. Total results: " + results.size());
            }
        };

        worker.execute();
    }

    // ===== Export CSV =====
    private void exportCSV() {
        if (results.isEmpty()) return;
        try (PrintWriter pw = new PrintWriter("binance_swing_results.csv")) {
            pw.println("Symbol,LastPrice,ImpulseMove%,ConsolidationRange%,LocationScore,Volume24h");
            for (SwingCandidate c : results) {
                pw.printf("%s,%.6f,%.2f,%.2f,%.2f,%.0f%n",
                        c.symbol, c.lastPrice, c.impulseMovePct, c.consolidationRangePct, c.locationScore, c.volume24h);
            }
            JOptionPane.showMessageDialog(this, "CSV exported successfully!");
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Error exporting CSV: " + e.getMessage());
        }
    }

    // ===== SwingCandidate =====
    public static class SwingCandidate {
        String symbol;
        double lastPrice;
        double impulseMovePct;
        double consolidationRangePct;
        double locationScore;
        double volume24h;

        public SwingCandidate(String symbol, double lastPrice, double impulseMovePct,
                              double consolidationRangePct, double locationScore, double volume24h) {
            this.symbol = symbol;
            this.lastPrice = lastPrice;
            this.impulseMovePct = impulseMovePct;
            this.consolidationRangePct = consolidationRangePct;
            this.locationScore = locationScore;
            this.volume24h = volume24h;
        }
    }

    // ===== Binance API Helpers =====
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

    public static JSONObject fetchJson(String urlStr) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(new URL(urlStr).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONObject(sb.toString());
    }

    public static JSONArray fetchKlines(String symbol, String interval, int limit) throws Exception {
        String url = String.format(
                "https://fapi.binance.com/fapi/v1/klines?symbol=%s&interval=%s&limit=%d",
                symbol, interval, limit);
        BufferedReader br = new BufferedReader(new InputStreamReader(new URL(url).openStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return new JSONArray(sb.toString());
    }

    public static double fetch24hQuoteVolume(String symbol) throws Exception {
        JSONObject obj = fetchJson("https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=" + symbol);
        return obj.getDouble("quoteVolume");
    }

    // ===== Core logic =====
    public static SwingCandidate processSymbol(String symbol, String interval,
                                                int impulseCandles, int consCandles, double minVolume,
                                                double minImpulsePct, double maxConsRatio, double minLocation) {
        try {
            double volume24h = fetch24hQuoteVolume(symbol);
            if (volume24h < minVolume) return null;

            int totalCandles = impulseCandles + consCandles;
            JSONArray klines = fetchKlines(symbol, interval, totalCandles);
            if (klines.length() < totalCandles) return null;

            int bullish = 0;
            double impulseHigh = Double.MIN_VALUE;
            double impulseLow = Double.MAX_VALUE;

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

            double impulseMovePct = (impulseHigh - impulseLow) / impulseLow * 100;
            if (impulseMovePct < minImpulsePct) return null;

            double consHigh = Double.MIN_VALUE;
            double consLow = Double.MAX_VALUE;

            for (int i = impulseCandles; i < totalCandles; i++) {
                JSONArray k = klines.getJSONArray(i);
                consHigh = Math.max(consHigh, k.getDouble(2));
                consLow = Math.min(consLow, k.getDouble(3));
            }

            double consRangePct = (consHigh - consLow) / impulseHigh * 100;
            if (consRangePct > impulseMovePct * maxConsRatio) return null;

            double consMid = (consHigh + consLow) / 2.0;
            double locationScore = (consMid - impulseLow) / (impulseHigh - impulseLow);
            if (locationScore < minLocation) return null;

            double lastPrice = klines.getJSONArray(totalCandles - 1).getDouble(4);

            return new SwingCandidate(symbol, lastPrice, impulseMovePct, consRangePct, locationScore, volume24h);
        } catch (Exception e) {
            return null;
        }
    }

    // ===== Main =====
    public static void main(String[] args) {
        SwingUtilities.invokeLater(BinanceSwingScannerGUI::new);
    }
}
