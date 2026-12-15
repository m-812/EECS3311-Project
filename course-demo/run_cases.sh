#!/bin/bash
cd "$(dirname "$0")" || exit 1
: "${KUMA_API_KEY:?Export KUMA_API_KEY first}"
: "${LLM_API_KEY:?Export LLM_API_KEY first}"
export KUMA_MAX_STEPS=3
max_attempts=${1:-15}
mkdir -p results evidence/logs
trap 'echo "Stopped."; exit 130' INT

completed() {
  ls results/run_*.json 2>/dev/null | grep -vc -e '-case\.json$'
}

for ((attempt = 1; attempt <= max_attempts; attempt++)); do
  done_count=$(completed)
  if [ "$done_count" -ge 10 ]; then
    break
  fi
  log="evidence/logs/$(date +%Y-%m-%d_%H-%M-%S)_attempt-$attempt.log"
  echo "=== Attempt $attempt of at most $max_attempts, $done_count of 10 completed ===" | tee "$log"
  docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e KUMA_MAX_STEPS \
    --mount "type=bind,source=$PWD/results,target=/results" \
    java-agent-eval:course 2>&1 | tee -i -a "$log"
  code=${PIPESTATUS[0]}
  echo "Case file: $(ls -t results/run_*-case.json 2>/dev/null | head -1)" | tee -a "$log"
  echo "Exit code: $code" | tee -a "$log"
done

python3 collect_cases.py
