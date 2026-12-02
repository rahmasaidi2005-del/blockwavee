#!/bin/sh
# Serveur : broker JMS + noeud blockchain (9001) + registre RMI (1099) + mineur + prix
java -cp "target/classes:target/lib/*" tn.fss.blockwave.server.ServerMain
