#!/usr/bin/env bash
set -Eeuo pipefail

if [[ $# -ne 2 ]]; then
    echo "Uso: $0 <checkout-original> <pasta-dos-resultados>" >&2
    exit 2
fi
baseline=$(cd "$1" && pwd)
atual=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
mkdir -p "$2"
resultados=$(cd "$2" && pwd)
jacoco=org.jacoco:jacoco-maven-plugin:0.8.13
export TZ=UTC

medir() {
    local nome=$1 checkout=$2 ordem=$3 destino
    destino="$resultados/$nome"
    mkdir -p "$destino"
    (
        set -e
        cd "$checkout"
        /usr/bin/time -f '%e' -o "$destino/segundos.txt" ./mvnw -B -ntp \
            -Dlogging.level.org.springframework.test.context.cache=DEBUG \
            -Dsurefire.runOrder="$ordem" clean "$jacoco:prepare-agent" test "$jacoco:report" \
            > "$destino/maven.log" 2>&1
        cp target/site/jacoco/jacoco.csv "$destino/"
    )
    git -C "$checkout" rev-parse HEAD > "$destino/commit.txt"
    awk '/Creating container for image: pgvector\/pgvector:pg17/ {total++} END {print total + 0}' \
        "$destino/maven.log" > "$destino/postgres.txt"
    awk '/Spring test ApplicationContext cache statistics/ {last=$0} END {print last; if (!length(last)) exit 1}' \
        "$destino/maven.log" > "$destino/cache-spring.txt"
    awk -F, 'NR > 1 {perdidas+=$4; cobertas+=$5} END {printf "%.2f%% de instruções\n", 100*cobertas/(perdidas+cobertas)}' \
        "$destino/jacoco.csv" > "$destino/cobertura.txt"
    printf '%s: %ss; %s inicializações de PostgreSQL; %s\n' "$nome" \
        "$(cat "$destino/segundos.txt")" "$(cat "$destino/postgres.txt")" "$(cat "$destino/cobertura.txt")"
}

medir antes "$baseline" alphabetical
medir depois "$atual" alphabetical
medir ordem-inversa "$atual" reversealphabetical
for nome in depois ordem-inversa; do
    if [[ $(cat "$resultados/$nome/postgres.txt") != 1 ]]; then
        echo "Esperávamos uma inicialização de PostgreSQL em $nome." >&2
        exit 1
    fi
done
git -C "$atual" diff --exit-code
