package tn.fss.blockwave.server;

import tn.fss.blockwave.blockchain.Block;
import tn.fss.blockwave.blockchain.Blockchain;
import tn.fss.blockwave.common.Messaging;
import tn.fss.blockwave.common.Transaction;

import java.util.ArrayList;
import java.util.List;

/**
 * Service de minage : consomme la Queue JMS "txPending", groupe jusqu'a 5 transactions,
 * fait la preuve de travail, ajoute le bloc, le diffuse aux noeuds (TCP) et notifie les utilisateurs (Topic JMS).
 */
public class Miner implements Runnable {
    private static final String MINER_ADDRESS = "MINER";
    private final ServerContext ctx;

    public Miner(ServerContext ctx) { this.ctx = ctx; }

    @Override public void run() {
        try (Messaging.Poller queue = ctx.bus.openQueue("txPending")) {
            while (!Thread.currentThread().isInterrupted()) {
                String first = queue.receive(1000);
                if (first == null) continue;
                List<Transaction> batch = new ArrayList<>();
                batch.add(Transaction.fromWire(first));
                long deadline = System.currentTimeMillis() + 2000;           // on attend un peu pour grouper
                while (batch.size() < 5 && System.currentTimeMillis() < deadline) {
                    String s = queue.receive(500);
                    if (s == null) break;
                    batch.add(Transaction.fromWire(s));
                }
                mine(batch);
            }
        } catch (Exception e) {
            System.err.println("[mineur] arrete : " + e.getMessage());
        }
    }

    private void mine(List<Transaction> batch) {
        Blockchain chain = ctx.chain;
        List<Transaction> valid = chain.filterValid(batch);
        for (Transaction t : batch) if (!valid.contains(t) && !chain.contains(t.getId())) ctx.mempool.remove(t.getId());
        if (valid.isEmpty()) return;

        List<Transaction> txs = new ArrayList<>();
        txs.add(Transaction.system(Transaction.COINBASE, MINER_ADDRESS, Blockchain.REWARD));   // recompense
        txs.addAll(valid);
        Block block = new Block(chain.length(), chain.last().getHash(), System.currentTimeMillis(), txs);
        long t0 = System.currentTimeMillis();
        block.mine(Blockchain.DIFFICULTY);

        if (chain.addBlock(block)) {
            System.out.println("[mineur] bloc #" + block.getIndex() + " mine en " + (System.currentTimeMillis() - t0)
                    + " ms (" + valid.size() + " tx) hash=" + block.getHash().substring(0, 12));
            ctx.node.broadcast(block);
            for (Transaction t : valid) {
                ctx.mempool.remove(t.getId());
                String msg = "Transaction " + t.getId().substring(0, 8) + " confirmee dans le bloc #" + block.getIndex();
                if (!t.isSystem()) ctx.notifyUser(t.getFrom(), msg);
                ctx.notifyUser(t.getTo(), msg + " (+" + t.getAmountBtc() + " BTC)");
            }
        } else {
            // un bloc recu d'un pair nous a devances : on remet les transactions en file
            System.out.println("[mineur] bloc rejete (chaine modifiee entre-temps), on re-essaie");
            for (Transaction t : valid) {
                try { ctx.bus.send("txPending", t.toWire(), null); } catch (Exception ignored) { }
            }
        }
    }
}
