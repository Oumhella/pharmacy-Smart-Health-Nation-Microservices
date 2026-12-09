#!/usr/bin/env bash
# Creates the shared Kafka topics of the deployment plan (section 4.3) and their .dlq, on the
# control-plane broker. The broker does not create topics by itself (auto-create is off).
#
# Usage, on the Kafka LXC (172.16.1.244) once the broker runs (scripts/control-plane.sh kafka):
#   scripts/create-kafka-topics.sh
# Safe to run again: existing topics are kept. Single broker: replication factor 1.
set -euo pipefail

CONTAINER="${KAFKA_CONTAINER:-kafka}"
PARTITIONS="${KAFKA_PARTITIONS:-3}"
TOPICS=(
  g4.dossier.research-consented   # A: ms-mdp-clinique -> ms-entrepot-omop
  g5.discharge.finalized          # B: G5 (scribe, discharge, exchange) -> ms-mdp-clinique, ms-facturation-amo
  g2.dispensation.completed       # C: ms-pharmacy-sentinel -> ms-mdp-clinique, ms-facturation-amo
)

kafka_topics() { docker exec "$CONTAINER" /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 "$@"; }

for topic in "${TOPICS[@]}"; do
  for name in "$topic" "$topic.dlq"; do
    kafka_topics --create --if-not-exists --topic "$name" --partitions "$PARTITIONS" --replication-factor 1 >/dev/null
    echo "  $name"
  done
done
echo "Topics on the broker:"
kafka_topics --list
