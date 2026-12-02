#!/bin/sh
# Tableau de bord de supervision (UDP)
java -cp "target/classes:target/lib/*" tn.fss.blockwave.monitoring.MonitorMain
