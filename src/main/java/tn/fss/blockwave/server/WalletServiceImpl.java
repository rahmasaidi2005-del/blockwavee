package tn.fss.blockwave.server;

import tn.fss.blockwave.common.ServiceException;
import tn.fss.blockwave.common.Transaction;
import tn.fss.blockwave.common.WalletService;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.List;

public class WalletServiceImpl extends UnicastRemoteObject implements WalletService {
    private final ServerContext ctx;

    public WalletServiceImpl(ServerContext ctx) throws RemoteException { super(1100); this.ctx = ctx; }

    @Override public double getBalance(String token) throws ServiceException {
        return ctx.chain.balanceOf(ctx.requireAddress(token)) / (double) Transaction.SATS;
    }

    @Override public List<Transaction> getHistory(String token) throws ServiceException {
        return new ArrayList<>(ctx.chain.historyOf(ctx.requireAddress(token)));
    }

    @Override public List<Transaction> getPending(String token) throws ServiceException {
        String a = ctx.requireAddress(token);
        List<Transaction> out = new ArrayList<>();
        for (Transaction t : ctx.mempool.values()) if (a.equals(t.getFrom()) || a.equals(t.getTo())) out.add(t);
        return out;
    }

    @Override public int getChainHeight() { return ctx.chain.length(); }
}
