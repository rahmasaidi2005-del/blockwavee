package tn.fss.blockwave.node;

import tn.fss.blockwave.blockchain.Blockchain;
import tn.fss.blockwave.common.Config;
import tn.fss.blockwave.monitoring.HeartbeatSender;

import java.util.Arrays;
import java.util.List;

/**
 * Noeud blockchain autonome (sans mineur) : java ... NodeMain 9002 localhost:9001,localhost:9003
 * Il valide et stocke les blocs, et se resynchronise tout seul s'il a ete arrete.
 */
public class NodeMain {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 9002;
        List<String> peers = args.length > 1 ? Arrays.asList(args[1].split(",")) : List.of("localhost:9001");
        Blockchain chain = new Blockchain();
        PeerNode node = new PeerNode(chain, port, peers);
        node.start();
        HeartbeatSender.start("node-" + port, chain::length);
        System.out.println("Noeud " + port + " demarre. Supervision UDP -> " + Config.get("monitor.host") + ":" + Config.get("monitor.port"));
        while (true) {
            Thread.sleep(5000);
            System.out.println("[node-" + port + "] hauteur=" + chain.length() + " dernier=" + chain.last().getHash().substring(0, 12));
        }
    }
}
