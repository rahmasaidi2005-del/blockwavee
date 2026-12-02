package tn.fss.blockwave.server;

import org.apache.activemq.broker.BrokerService;
import tn.fss.blockwave.common.Config;
import tn.fss.blockwave.common.Messaging;
import tn.fss.blockwave.monitoring.HeartbeatSender;
import tn.fss.blockwave.node.PeerNode;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Arrays;
import java.util.List;

/**
 * Point d'entree du serveur : demarre dans l'ordre
 * 1. broker JMS (ActiveMQ embarque)   2. noeud blockchain TCP   3. registre RMI + services (nommes pour JNDI)
 * 4. mineur (consommateur Queue)      5. flux de prix (Topic)   6. heartbeat UDP
 */
public class ServerMain {
    public static void main(String[] args) throws Exception {
        ServerContext ctx = new ServerContext();

        BrokerService broker = new BrokerService();
        broker.setBrokerName("blockwave");
        broker.setPersistent(false);
        broker.setUseJmx(false);
        broker.addConnector(Config.get("jms.bind"));
        broker.start();
        ctx.bus = new Messaging(Config.get("jms.url"));
        System.out.println("[jms] broker demarre sur " + Config.get("jms.bind"));

        List<String> peers = Arrays.asList(Config.get("node.peers").split(","));
        ctx.node = new PeerNode(ctx.chain, Config.getInt("node.port"), peers);
        ctx.node.start();

        Registry registry = LocateRegistry.createRegistry(Config.getInt("rmi.port"));
        PaymentServiceImpl payment = new PaymentServiceImpl(ctx);
        TradingServiceImpl trading = new TradingServiceImpl(ctx, payment);
        registry.rebind("AuthService", new AuthServiceImpl(ctx));
        registry.rebind("WalletService", new WalletServiceImpl(ctx));
        registry.rebind("PaymentService", payment);
        registry.rebind("TradingService", trading);
        System.out.println("[rmi] services publies : " + Arrays.toString(registry.list()));

        Thread miner = new Thread(new Miner(ctx), "miner");
        miner.setDaemon(true);
        miner.start();
        Thread feed = new Thread(new PriceFeed(ctx, trading), "price-feed");
        feed.setDaemon(true);
        feed.start();
        HeartbeatSender.start("server", ctx.chain::length);

        System.out.println("=== BlockWave serveur pret ===");
        Thread.currentThread().join();
    }
}
