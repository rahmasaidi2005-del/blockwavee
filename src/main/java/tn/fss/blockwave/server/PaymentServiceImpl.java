package tn.fss.blockwave.server;

import tn.fss.blockwave.common.PaymentService;
import tn.fss.blockwave.common.ServiceException;
import tn.fss.blockwave.common.Transaction;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

public class PaymentServiceImpl extends UnicastRemoteObject implements PaymentService {
    private final ServerContext ctx;

    public PaymentServiceImpl(ServerContext ctx) throws RemoteException { super(1100); this.ctx = ctx; }

    @Override
    public String send(String token, Transaction tx) throws ServiceException {
        String me = ctx.requireAddress(token);
        return validateAndSubmit(me, tx);
    }

    /** Verifie la transaction (proprietaire, signature, doublon, solde disponible) puis l'envoie au mineur. */
    synchronized String validateAndSubmit(String me, Transaction tx) throws ServiceException {
        if (tx == null || tx.isSystem()) throw new ServiceException("Transaction refusee");
        if (!me.equals(tx.getFrom())) throw new ServiceException("Vous ne pouvez envoyer que depuis votre adresse");
        if (!tx.verifySignature()) throw new ServiceException("Signature invalide");
        if (ctx.chain.contains(tx.getId()) || ctx.mempool.containsKey(tx.getId()))
            throw new ServiceException("Transaction deja connue (rejeu refuse)");
        long available = ctx.chain.balanceOf(me) - ctx.pendingOut(me);       // solde moins les envois en attente
        if (tx.getAmount() > available) throw new ServiceException("Solde insuffisant (disponible : "
                + available / (double) Transaction.SATS + " BTC)");
        ctx.submit(tx);
        ctx.notifyUser(me, "Transaction " + tx.getId().substring(0, 8) + " envoyee : en attente de minage");
        return tx.getId();
    }
}
