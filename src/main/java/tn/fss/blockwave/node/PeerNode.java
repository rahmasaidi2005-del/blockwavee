package tn.fss.blockwave.node;

import tn.fss.blockwave.blockchain.Block;
import tn.fss.blockwave.blockchain.Blockchain;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Noeud du reseau P2P (Sockets TCP).
 * - ServerSocket : recoit les blocs des autres noeuds (un thread par connexion).
 * - broadcast() : envoie un nouveau bloc a tous les pairs.
 * - syncFromPeers() : demande la chaine des pairs et adopte la plus longue (consensus + reprise apres panne).
 */
public class PeerNode {
    private static final String FILTER = "tn.fss.blockwave.**;java.util.**;java.lang.*;!*";

    private final Blockchain chain;
    private final int port;
    private final List<String> peers;
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r); t.setDaemon(true); return t;
    });
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "p2p-sync"); t.setDaemon(true); return t;
    });
    private volatile boolean running = true;
    private ServerSocket server;

    public PeerNode(Blockchain chain, int port, List<String> peers) {
        this.chain = chain; this.port = port; this.peers = peers;
    }

    public void start() throws IOException {
        server = new ServerSocket(port);
        Thread t = new Thread(this::acceptLoop, "p2p-accept-" + port);
        t.setDaemon(true);
        t.start();
        // synchronisation periodique : un noeud qui revient apres une panne rattrape son retard
        scheduler.scheduleWithFixedDelay(this::syncFromPeers, 3, 8, TimeUnit.SECONDS);
        log("ecoute sur le port " + port + ", pairs = " + peers);
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        scheduler.shutdownNow();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();
                pool.submit(() -> handle(s));
            } catch (IOException e) {
                if (running) log("accept: " + e.getMessage());
            }
        }
    }

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(10_000);
            ObjectOutputStream out = new ObjectOutputStream(sock.getOutputStream());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(sock.getInputStream());
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(FILTER));
            Message m = (Message) in.readObject();
            switch (m.type) {
                case "NEW_BLOCK" -> {
                    boolean ok = m.block != null && chain.addBlock(m.block);
                    out.writeObject(new Message(ok ? "ACK" : "REJECT"));
                    out.flush();
                    if (ok) {
                        log("bloc #" + m.block.getIndex() + " recu et valide");
                        broadcast(m.block);                       // gossip : on le relaie aux autres
                    } else if (m.block != null && m.block.getIndex() >= chain.length()) {
                        pool.submit(this::syncFromPeers);          // on a du retard : on resynchronise
                    }
                }
                case "GET_CHAIN" -> {
                    out.writeObject(new Message("CHAIN", null, chain.snapshot()));
                    out.flush();
                }
                default -> { out.writeObject(new Message("REJECT")); out.flush(); }
            }
        } catch (Exception e) {
            log("connexion entrante: " + e.getMessage());
        }
    }

    /** Envoie un bloc a tous les pairs (en parallele, sans bloquer l'appelant). */
    public void broadcast(Block b) {
        for (String peer : peers) pool.submit(() -> send(peer, new Message("NEW_BLOCK", b, null)));
    }

    /** Demande la chaine de chaque pair et adopte la plus longue valide. */
    public void syncFromPeers() {
        for (String peer : peers) {
            Message r = send(peer, new Message("GET_CHAIN"));
            if (r != null && r.chain != null && chain.replaceIfLonger(r.chain)) {
                log("chaine remplacee par celle de " + peer + " (hauteur " + chain.length() + ")");
            }
        }
    }

    private Message send(String peer, Message m) {
        String[] hp = peer.split(":");
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(hp[0], Integer.parseInt(hp[1])), 1500);
            s.setSoTimeout(10_000);
            ObjectOutputStream out = new ObjectOutputStream(s.getOutputStream());
            out.flush();
            ObjectInputStream in = new ObjectInputStream(s.getInputStream());
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(FILTER));
            out.writeObject(m);
            out.flush();
            return (Message) in.readObject();
        } catch (Exception e) {
            return null;   // pair hors ligne : on continue (tolerance aux pannes)
        }
    }

    private void log(String msg) { System.out.println("[P2P:" + port + "] " + msg); }
}
