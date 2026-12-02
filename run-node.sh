#!/bin/sh
# Noeud blockchain supplementaire : ./run-node.sh 9002 localhost:9001,localhost:9003
java -cp "target/classes:target/lib/*" tn.fss.blockwave.node.NodeMain "${1:-9002}" "${2:-localhost:9001,localhost:9003}"
