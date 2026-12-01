#!/usr/bin/env bash
# Publica o jar de uma release no Modrinth e no Hangar. É de lá que os painéis de hospedagem puxam
# o instalador de plugins de um clique: o dono busca "Rivoo", clica em Instalar e pronto.
#
# Uso: TAG=v1.5.0 scripts/publicar-nas-lojas.sh
#
#   MODRINTH_TOKEN    token pessoal do Modrinth (escopos: PROJECT_READ, VERSION_CREATE, VERSION_READ). Sem ele, pula.
#   MODRINTH_PROJECT  slug ou id do projeto no Modrinth (padrão: rivoo)
#   HANGAR_API_KEY    chave de API do Hangar (permissão: create_version). Sem ela, pula.
#   HANGAR_PROJECT    slug do projeto no Hangar (padrão: Rivoo)
#
# Rodar de novo com a mesma TAG não duplica: a versão que já existe numa loja é pulada.
set -euo pipefail

: "${TAG:?informe TAG, por exemplo v1.5.0}"
VERSION="${TAG#v}"
MODRINTH_PROJECT="${MODRINTH_PROJECT:-rivoo}"
HANGAR_PROJECT="${HANGAR_PROJECT:-Rivoo}"
UA="payera-br/rivoo-minecraft-plugin/${VERSION}"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

gh release download "$TAG" --pattern "rivoo-minecraft-${VERSION}.jar" --dir "$WORK"
JAR="$WORK/rivoo-minecraft-${VERSION}.jar"
CHANGELOG="$(gh release view "$TAG" --json body --jq .body)"

# Versões do jogo de 1.8.8 em diante (o jar roda de 1.8.8 ao mais novo).
at_least() { [ "$(printf '%s\n%s\n' "$1" "$2" | sort -V | head -1)" = "$1" ]; }

publish_modrinth() {
  if [ -z "${MODRINTH_TOKEN:-}" ]; then echo "Modrinth: sem MODRINTH_TOKEN, pulando."; return; fi
  local api=https://api.modrinth.com/v2
  # Autenticado também nas leituras: projeto em rascunho (antes da aprovação) é 404 sem token.
  local auth=(-H "Authorization: $MODRINTH_TOKEN")
  if curl -sS --fail-with-body -A "$UA" "${auth[@]}" "$api/project/$MODRINTH_PROJECT/version" \
    | jq -e --arg v "$VERSION" 'any(.[]; .version_number == $v)' >/dev/null; then
    echo "Modrinth: $VERSION já publicada."; return
  fi
  local games
  games="$(curl -sS --fail-with-body -A "$UA" "$api/tag/game_version" | jq -r '.[] | select(.version_type == "release") | .version' \
    | while read -r v; do if at_least 1.8.8 "$v"; then echo "$v"; fi; done | jq -R . | jq -sc .)"
  local project_id
  project_id="$(curl -sS --fail-with-body -A "$UA" "${auth[@]}" "$api/project/$MODRINTH_PROJECT" | jq -r .id)"
  jq -n --arg v "$VERSION" --arg log "$CHANGELOG" --arg pid "$project_id" --argjson games "$games" '{
      name: ("Rivoo " + $v), version_number: $v, changelog: $log, project_id: $pid,
      version_type: "release", featured: true, dependencies: [], game_versions: $games,
      loaders: ["bukkit", "spigot", "paper", "purpur", "folia", "velocity", "bungeecord", "waterfall"],
      file_parts: ["file"], primary_file: "file"
    }' >"$WORK/modrinth.json"
  curl -sS --fail-with-body -A "$UA" "${auth[@]}" "$api/version" \
    -F "data=<$WORK/modrinth.json;type=application/json" \
    -F "file=@$JAR;type=application/java-archive"; echo
  echo "Modrinth: $VERSION publicada."
}

publish_hangar() {
  if [ -z "${HANGAR_API_KEY:-}" ]; then echo "Hangar: sem HANGAR_API_KEY, pulando."; return; fi
  local api=https://hangar.papermc.io/api/v1
  if curl -sSf -o /dev/null -A "$UA" "$api/projects/$HANGAR_PROJECT/versions/$VERSION" 2>/dev/null; then
    echo "Hangar: $VERSION já publicada."; return
  fi
  local jwt
  jwt="$(curl -sS --fail-with-body -A "$UA" -X POST "$api/authenticate?apiKey=$HANGAR_API_KEY" | jq -r .token)"
  # Cada versão do jogo, explícita (o Hangar agrupa por versão principal em subVersions).
  local paper velocity waterfall
  paper="$(curl -sS --fail-with-body -A "$UA" "$api/platforms/PAPER/versions" \
    | jq -r '.[] | if (.subVersions | length) > 0 then .subVersions[] else .version end' \
    | while read -r v; do if at_least 1.8.8 "$v"; then echo "$v"; fi; done | jq -R . | jq -sc .)"
  velocity="$(curl -sS --fail-with-body -A "$UA" "$api/platforms/VELOCITY/versions" | jq -r '.[].version' \
    | while read -r v; do if at_least 3.3 "$v"; then echo "$v"; fi; done | jq -R . | jq -sc .)"
  waterfall="$(curl -sS --fail-with-body -A "$UA" "$api/platforms/WATERFALL/versions" | jq -c '[.[].version]')"
  jq -n --arg v "$VERSION" --arg log "$CHANGELOG" \
    --argjson paper "$paper" --argjson velocity "$velocity" --argjson waterfall "$waterfall" '{
      version: $v, channel: "Release", description: $log,
      platformDependencies: {PAPER: $paper, VELOCITY: $velocity, WATERFALL: $waterfall},
      pluginDependencies: {},
      files: [{platforms: ["PAPER", "VELOCITY", "WATERFALL"]}]
    }' >"$WORK/hangar.json"
  curl -sS --fail-with-body -A "$UA" -H "Authorization: Bearer $jwt" "$api/projects/$HANGAR_PROJECT/upload" \
    -F "versionUpload=<$WORK/hangar.json;type=application/json" \
    -F "files=@$JAR;type=application/java-archive"; echo
  echo "Hangar: $VERSION publicada."
}

publish_modrinth
publish_hangar
