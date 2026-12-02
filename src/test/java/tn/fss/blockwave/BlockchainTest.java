package tn.fss.blockwave;

import org.junit.jupiter.api.Test;
import tn.fss.blockwave.blockchain.Block;
import tn.fss.blockwave.blockchain.Blockchain;
import tn.fss.blockwave.common.CryptoUtil;
import tn.fss.blockwave.common.Transaction;

import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BlockchainTest {
    private static Block mine(Blockchain c, List<Transaction> txs) {
        List<Transaction> all = new ArrayList<>();
        all.add(Transaction.system(Transaction.COINBASE, "MINER", Blockchain.REWARD));
        all.addAll(txs);
        Block b = new Block(c.length(), c.last().getHash(), System.currentTimeMillis(), all);
        b.mine(Blockchain.DIFFICULTY);
        return b;
    }

    @Test void minedHashStartsWithZeros() {
        Block b = new Block(1, "0", 1L, new ArrayList<>());
        b.mine(3);
        assertTrue(b.getHash().startsWith("000"));
    }

    @Test void paymentMovesBalance() {
        KeyPair kp = CryptoUtil.generateKeyPair();
        String pub = CryptoUtil.encodePublic(kp.getPublic()), alice = CryptoUtil.addressOf(pub);
        Blockchain c = new Blockchain();
        assertTrue(c.addBlock(mine(c, List.of(Transaction.system(Transaction.EXCHANGE, alice, 5 * Transaction.SATS)))));
        Transaction t = Transaction.unsigned(alice, "bob", 2 * Transaction.SATS, pub);
        t.sign(kp.getPrivate());
        assertTrue(c.addBlock(mine(c, List.of(t))));
        assertEquals(3 * Transaction.SATS, c.balanceOf(alice));
    }

    @Test void doubleSpendIsRejected() {
        KeyPair kp = CryptoUtil.generateKeyPair();
        String pub = CryptoUtil.encodePublic(kp.getPublic()), alice = CryptoUtil.addressOf(pub);
        Blockchain c = new Blockchain();
        c.addBlock(mine(c, List.of(Transaction.system(Transaction.EXCHANGE, alice, 5 * Transaction.SATS))));
        Transaction t = Transaction.unsigned(alice, "bob", 2 * Transaction.SATS, pub);
        t.sign(kp.getPrivate());
        assertTrue(c.addBlock(mine(c, List.of(t))));
        assertFalse(c.addBlock(mine(c, List.of(t))), "la meme transaction ne peut pas etre rejouee");
    }

    @Test void tamperedBlockIsRejected() {
        Blockchain c = new Blockchain();
        Block b = mine(c, List.of());
        b.forceNonce(b.getNonce() + 1);
        assertFalse(c.addBlock(b));
    }

    @Test void longestChainWins() {
        Blockchain a = new Blockchain(), b = new Blockchain();
        a.addBlock(mine(a, List.of()));
        assertTrue(b.replaceIfLonger(a.snapshot()));
        assertEquals(a.length(), b.length());
    }
}
