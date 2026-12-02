package tn.fss.blockwave.client;

import tn.fss.blockwave.common.*;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/**
 * Client Swing (theme sombre). Utilise :
 *  - JNDI + RMI  : retrouve AuthService / WalletService / PaymentService / TradingService par leur nom
 *  - JMS (Topics): prix en direct et notifications (filtrees pour notre adresse)
 * La transaction est SIGNEE ici, avec la cle privee locale, avant l'envoi.
 */
public class ClientApp extends JFrame {
    static final Color BG = new Color(0x0F1420), CARD = new Color(0x1A2132), AMBER = new Color(0xF5A623),
            TXT = new Color(0xE8ECF4), MUT = new Color(0x9AA6BD), GREEN = new Color(0x3DDC97);

    private AuthService auth; private WalletService wallet; private PaymentService pay; private TradingService trading;
    private Messaging bus;
    private String token, address, username;
    private KeyStoreFile keys;

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final JLabel addressLbl = label("", MUT), btcLbl = label("0.0000 BTC", TXT), usdLbl = label("0.00 USD", MUT),
            priceLbl = label("-- USD", AMBER), heightLbl = label("", MUT);
    private final DefaultTableModel history = new DefaultTableModel(new String[]{"Date", "De", "Vers", "Montant (BTC)", "Statut"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final DefaultListModel<String> notifs = new DefaultListModel<>();

    public ClientApp() {
        super("BlockWave");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(520, 720);
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        try {
            auth = Config.lookup("AuthService", AuthService.class);       // JNDI -> RMI
            wallet = Config.lookup("WalletService", WalletService.class);
            pay = Config.lookup("PaymentService", PaymentService.class);
            trading = Config.lookup("TradingService", TradingService.class);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "Serveur injoignable (" + Config.get("rmi.url") + ") :\n" + e.getMessage());
            System.exit(1);
        }
        root.add(loginPanel(), "login");
        add(root);
        cards.show(root, "login");
    }

    // ---------------------------------------------------------------- composants
    static JLabel label(String t, Color c) { JLabel l = new JLabel(t); l.setForeground(c); l.setFont(new Font("SansSerif", Font.PLAIN, 14)); return l; }
    static JPanel panel(LayoutManager m) { JPanel p = new JPanel(m); p.setBackground(BG); p.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16)); return p; }
    static JTextField field(String tip) {
        JTextField f = new JTextField(); f.setBackground(CARD); f.setForeground(TXT); f.setCaretColor(TXT);
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(0x2A3349)), BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        f.setToolTipText(tip); return f;
    }
    static JButton button(String t, boolean primary) {
        JButton b = new JButton(t); b.setFocusPainted(false); b.setFont(new Font("SansSerif", Font.BOLD, 14));
        b.setBackground(primary ? AMBER : CARD); b.setForeground(primary ? BG : TXT); b.setOpaque(true); b.setBorderPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16)); return b;
    }
    static JComponent row(String title, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, 4)); p.setOpaque(false);
        p.add(label(title, MUT), BorderLayout.NORTH); p.add(c); p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62)); return p;
    }

    private <T> void async(Callable<T> job, Consumer<T> ok) {
        new Thread(() -> {
            try { T r = job.call(); SwingUtilities.invokeLater(() -> ok.accept(r)); }
            catch (Exception e) { SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, e.getMessage(), "Erreur", JOptionPane.WARNING_MESSAGE)); }
        }, "rmi-call").start();
    }

    private static long toSats(String s) { return Math.round(Double.parseDouble(s.trim().replace(',', '.')) * Transaction.SATS); }

    // ---------------------------------------------------------------- connexion
    private JPanel loginPanel() {
        JPanel p = panel(new GridBagLayout());
        JPanel box = new JPanel(); box.setOpaque(false); box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("BlockWave"); title.setForeground(AMBER); title.setFont(new Font("SansSerif", Font.BOLD, 34));
        JTextField user = field("Nom d'utilisateur"); JPasswordField pass = new JPasswordField(); pass.setBackground(CARD); pass.setForeground(TXT);
        pass.setCaretColor(TXT); pass.setBorder(user.getBorder());
        JButton login = button("Connexion", true), register = button("Creer un compte", false);
        box.add(title); box.add(Box.createVerticalStrut(24)); box.add(row("Nom d'utilisateur", user)); box.add(Box.createVerticalStrut(8));
        box.add(row("Mot de passe", pass)); box.add(Box.createVerticalStrut(16)); box.add(login); box.add(Box.createVerticalStrut(8)); box.add(register);
        box.setPreferredSize(new Dimension(320, 380)); p.add(box);

        login.addActionListener(e -> {
            String u = user.getText().trim(), pw = new String(pass.getPassword());
            async(() -> {
                if (!KeyStoreFile.exists(u)) throw new IllegalStateException("Aucune cle locale pour '" + u + "'. Creez d'abord un compte sur cette machine.");
                KeyStoreFile k = KeyStoreFile.load(u);
                String t = auth.login(u, pw);
                String a = auth.addressOf(t);
                if (!a.equals(CryptoUtil.addressOf(k.publicB64))) throw new IllegalStateException("La cle locale ne correspond pas au compte");
                return new Object[]{t, a, k};
            }, r -> enter(u, (String) r[0], (String) r[1], (KeyStoreFile) r[2]));
        });
        register.addActionListener(e -> {
            String u = user.getText().trim(), pw = new String(pass.getPassword());
            async(() -> {
                if (KeyStoreFile.exists(u)) throw new IllegalStateException("Une cle existe deja pour '" + u + "' sur cette machine");
                KeyStoreFile k = KeyStoreFile.create(u);                          // cles generees chez le client
                String a = CryptoUtil.addressOf(k.publicB64);
                auth.register(u, pw, a);
                String t = auth.login(u, pw);
                return new Object[]{t, a, k};
            }, r -> enter(u, (String) r[0], (String) r[1], (KeyStoreFile) r[2]));
        });
        return p;
    }

    private void enter(String u, String t, String a, KeyStoreFile k) {
        username = u; token = t; address = a; keys = k;
        try {
            bus = new Messaging(Config.get("jms.url"));
            bus.subscribe("prixBtc", null, m -> SwingUtilities.invokeLater(() -> priceLbl.setText(m + " USD")));
            bus.subscribe("notifications", address, m -> SwingUtilities.invokeLater(() -> {
                notifs.add(0, new SimpleDateFormat("HH:mm:ss").format(new Date()) + "  " + m);
                refresh();
            }));
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "JMS indisponible : " + e.getMessage());
        }
        root.add(mainPanel(), "main");
        cards.show(root, "main");
        setTitle("BlockWave - " + username);
        new Timer(5000, ev -> refresh()).start();
        refresh();
    }

    // ---------------------------------------------------------------- ecrans principaux
    private JComponent mainPanel() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setBackground(BG); tabs.setForeground(TXT);
        tabs.addTab("Portefeuille", walletTab());
        tabs.addTab("Trading", tradingTab());
        tabs.addTab("Paiement", paymentTab());
        tabs.addTab("Notifications", notifTab());
        return tabs;
    }

    private JPanel walletTab() {
        JPanel p = panel(new BorderLayout(0, 12));
        JPanel top = new JPanel(); top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS)); top.setBackground(CARD);
        top.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        addressLbl.setText("Adresse : " + address);
        btcLbl.setFont(new Font("SansSerif", Font.BOLD, 30));
        top.add(label("Solde (BTC fictifs)", MUT)); top.add(btcLbl); top.add(usdLbl); top.add(addressLbl); top.add(heightLbl);
        JTable table = new JTable(history); table.setBackground(CARD); table.setForeground(TXT); table.setGridColor(new Color(0x2A3349));
        table.getTableHeader().setBackground(BG); table.getTableHeader().setForeground(MUT); table.setRowHeight(26);
        JScrollPane sp = new JScrollPane(table); sp.getViewport().setBackground(CARD); sp.setBorder(BorderFactory.createEmptyBorder());
        JButton refresh = button("Actualiser", false); refresh.addActionListener(e -> refresh());
        p.add(top, BorderLayout.NORTH); p.add(sp); p.add(refresh, BorderLayout.SOUTH);
        return p;
    }

    private JPanel tradingTab() {
        JPanel p = panel(new BorderLayout());
        JPanel box = new JPanel(); box.setOpaque(false); box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        priceLbl.setFont(new Font("SansSerif", Font.BOLD, 34));
        JTextField amount = field("Montant BTC"); amount.setText("0.01"); JTextField limit = field("Prix limite USD");
        JButton buy = button("Acheter au marche", true), sell = button("Vendre au marche", false), lim = button("Ordre limite (achat)", false);
        box.add(label("BTC / USD en direct (JMS)", MUT)); box.add(priceLbl); box.add(Box.createVerticalStrut(20));
        box.add(row("Montant (BTC)", amount)); box.add(Box.createVerticalStrut(8)); box.add(row("Prix limite (USD)", limit));
        box.add(Box.createVerticalStrut(16)); box.add(buy); box.add(Box.createVerticalStrut(8)); box.add(sell); box.add(Box.createVerticalStrut(8)); box.add(lim);
        buy.addActionListener(e -> async(() -> trading.buy(token, Double.parseDouble(amount.getText().replace(',', '.'))), id -> refresh()));
        sell.addActionListener(e -> async(() -> {
            Transaction tx = Transaction.unsigned(address, Transaction.EXCHANGE, toSats(amount.getText()), keys.publicB64);
            tx.sign(keys.privateKey);
            return trading.sell(token, tx);
        }, id -> refresh()));
        lim.addActionListener(e -> async(() -> trading.limitBuy(token, Double.parseDouble(amount.getText().replace(',', '.')),
                Double.parseDouble(limit.getText().replace(',', '.'))), id -> refresh()));
        p.add(box, BorderLayout.NORTH);
        return p;
    }

    private JPanel paymentTab() {
        JPanel p = panel(new BorderLayout());
        JPanel box = new JPanel(); box.setOpaque(false); box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        JTextField to = field("Adresse destinataire"), amount = field("Montant BTC"); JLabel status = label(" ", GREEN);
        JButton send = button("Signer et envoyer", true);
        box.add(row("Adresse du destinataire (40 caracteres)", to)); box.add(Box.createVerticalStrut(8));
        box.add(row("Montant (BTC)", amount)); box.add(Box.createVerticalStrut(16)); box.add(send); box.add(Box.createVerticalStrut(12)); box.add(status);
        send.addActionListener(e -> async(() -> {
            Transaction tx = Transaction.unsigned(address, to.getText().trim(), toSats(amount.getText()), keys.publicB64);
            tx.sign(keys.privateKey);                                           // signature ECDSA locale
            return pay.send(token, tx);                                          // appel RMI
        }, id -> { status.setText("Envoyee : " + id.substring(0, 12) + "... (minage en cours)"); refresh(); }));
        p.add(box, BorderLayout.NORTH);
        return p;
    }

    private JPanel notifTab() {
        JPanel p = panel(new BorderLayout());
        JList<String> list = new JList<>(notifs); list.setBackground(CARD); list.setForeground(TXT);
        p.add(new JScrollPane(list)); return p;
    }

    // ---------------------------------------------------------------- donnees
    private void refresh() {
        if (token == null) return;
        async(() -> new Object[]{wallet.getBalance(token), trading.getUsdBalance(token), wallet.getHistory(token), wallet.getPending(token), wallet.getChainHeight()}, r -> {
            btcLbl.setText(String.format("%.4f BTC", (Double) r[0]));
            usdLbl.setText(String.format("%,.2f USD", (Double) r[1]));
            heightLbl.setText("Hauteur de la chaine : " + r[4]);
            history.setRowCount(0);
            fill((List<?>) r[3], "En attente");
            fill((List<?>) r[2], "Confirmee");
        });
    }

    private void fill(List<?> txs, String status) {
        SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm:ss");
        for (Object o : txs) {
            Transaction t = (Transaction) o;
            history.addRow(new Object[]{f.format(new Date(t.getTimestamp())), shortAddr(t.getFrom()), shortAddr(t.getTo()),
                    (t.getTo().equals(address) ? "+" : "-") + t.getAmountBtc(), status});
        }
    }

    private static String shortAddr(String a) { return a.length() > 12 ? a.substring(0, 6) + "..." + a.substring(a.length() - 4) : a; }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientApp().setVisible(true));
    }
}
