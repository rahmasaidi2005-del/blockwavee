package tn.fss.blockwave.node;

import tn.fss.blockwave.blockchain.Block;

import java.io.Serializable;
import java.util.ArrayList;

/** Message echange entre noeuds par TCP : NEW_BLOCK, GET_CHAIN, CHAIN, ACK, REJECT. */
public class Message implements Serializable {
    private static final long serialVersionUID = 1L;
    public final String type;
    public final Block block;
    public final ArrayList<Block> chain;

    public Message(String type) { this(type, null, null); }
    public Message(String type, Block block, ArrayList<Block> chain) {
        this.type = type; this.block = block; this.chain = chain;
    }
}
