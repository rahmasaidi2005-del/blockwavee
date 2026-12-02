package tn.fss.blockwave.server;

import tn.fss.blockwave.common.ServiceException;
import tn.fss.blockwave.common.Transaction;
import tn.fss.blockwave.common.TradingService;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Trading : le prix vient de PriceFeed. Achat = l'EXCHANGE cree les BTC ; vente = BTC envoyes a l'EXCHANGE. */
public class TradingServiceImpl extends UnicastRemoteObject implements TradingService {
    private record LimitOrder(String address, double amount, double limit) {}

    private final ServerContext ctx;
    private final PaymentServiceImpl payment;
    private volatile double price = 64_800.0;
    private final List<LimitOrder> orders = new ArrayList<>();

    public TradingServiceImpl(ServerContext ctx, PaymentServiceImpl payment) throws RemoteException {
        super(1100); this.ctx = ctx; this.payment = payment;
    }

    @Override public double getPrice() { return price; }

    @Override public double getUsdBalance(String token) throws ServiceException {
        return ctx.usd.getOrDefault(ctx.requireAddress(token), 0.0);
    }

    @Override public String buy(String token, double amountBtc) throws ServiceException {
        return execBuy(ctx.requireAddress(token), amountBtc, price);
    }

    private synchronized String execBuy(String address, double amountBtc, double atPrice) throws ServiceException {
        if (amountBtc <= 0) throw new ServiceException("Montant invalide");
        double cost = amountBtc * atPrice;
        if (ctx.usd.getOrDefault(address, 0.0) < cost) throw new ServiceException("Solde USD insuffisant (" + String.format("%.2f", cost) + " USD requis)");
        Transaction tx = Transaction.system(Transaction.EXCHANGE, address, Math.round(amountBtc * Transaction.SATS));
        ctx.submit(tx);
        ctx.usd.merge(address, -cost, Double::sum);
        ctx.notifyUser(address, String.format("Achat de %.4f BTC a %.2f USD : en attente de minage", amountBtc, atPrice));
        return tx.getId();
    }

    @Override public String sell(String token, Transaction signedTx) throws ServiceException {
        String me = ctx.requireAddress(token);
        if (signedTx == null || !Transaction.EXCHANGE.equals(signedTx.getTo())) throw new ServiceException("La vente doit etre adressee a l'EXCHANGE");
        String id;
        synchronized (this) {
            id = payment.validateAndSubmit(me, signedTx);
            ctx.usd.merge(me, signedTx.getAmountBtc() * price, Double::sum);
        }
        ctx.notifyUser(me, String.format("Vente de %.4f BTC a %.2f USD", signedTx.getAmountBtc(), price));
        return id;
    }

    @Override public synchronized String limitBuy(String token, double amountBtc, double limit) throws ServiceException {
        String me = ctx.requireAddress(token);
        if (amountBtc <= 0 || limit <= 0) throw new ServiceException("Montant ou prix invalide");
        orders.add(new LimitOrder(me, amountBtc, limit));
        ctx.notifyUser(me, String.format("Ordre limite enregistre : acheter %.4f BTC si prix <= %.2f", amountBtc, limit));
        return "ORDER-" + orders.size();
    }

    /** Appele par PriceFeed a chaque nouveau prix : execute les ordres limites atteints. */
    public synchronized void onPrice(double newPrice) {
        this.price = newPrice;
        for (Iterator<LimitOrder> it = orders.iterator(); it.hasNext(); ) {
            LimitOrder o = it.next();
            if (newPrice <= o.limit()) {
                it.remove();
                try { execBuy(o.address(), o.amount(), newPrice); }
                catch (ServiceException e) { ctx.notifyUser(o.address(), "Ordre limite annule : " + e.getMessage()); }
            }
        }
    }
}
