package tn.fss.blockwave.server;

import tn.fss.blockwave.blockchain.Blockchain;
import tn.fss.blockwave.common.Messaging;
import tn.fss.blockwave.common.ServiceException;
import tn.fss.blockwave.common.Transaction;
import tn.fss.blockwave.node.PeerNode;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Etat partage entre les services RMI, le mineur et le flux de prix. */
public class ServerContext {
    public record User(String name, String salt, String hash, String address) {}

    public final Blockchain chain = new Blockchain();
    public final Map<String, Transaction> mempool = new ConcurrentHashMap<>();   // transactions en attente de minage
    public final Map<String, User> users = new ConcurrentHashMap<>();            // nom -> utilisateur
    public final Map<String, String> sessions = new ConcurrentHashMap<>();       // jeton -> nom
    public final Map<String, Double> usd = new ConcurrentHashMap<>();            // adresse -> solde USD fictif
    public volatile Messaging bus;
    public volatile PeerNode node;

    public String requireAddress(String token) throws ServiceException {
        String name = token == null ? null : sessions.get(token);
        if (name == null) throw new ServiceException("Session invalide : reconnectez-vous");
        return users.get(name).address();
    }

    /** Somme des envois deja en attente de minage (evite la double depense). */
    public long pendingOut(String address) {
        long sum = 0;
        for (Transaction t : mempool.values()) if (address.equals(t.getFrom())) sum += t.getAmount();
        return sum;
    }

    /** Ajoute au mempool et publie dans la Queue JMS "tx.pending" : le mineur la prendra. */
    public void submit(Transaction tx) throws ServiceException {
        mempool.put(tx.getId(), tx);
        try {
            bus.send("txPending", tx.toWire(), null);
        } catch (Exception e) {
            mempool.remove(tx.getId());
            throw new ServiceException("Broker JMS indisponible : " + e.getMessage());
        }
    }

    public void notifyUser(String address, String text) {
        try { bus.send("notifications", text, address); } catch (Exception e) { System.err.println("[notif] " + e.getMessage()); }
    }
}
