#!/bin/bash
# VM에서 실행하는 배포 스크립트. GitHub Actions(.github/workflows/deploy.yml)가 소스를 풀어 놓고 부른다.
# 손으로 할 때도 ~/OWN-server 에서 `bash deploy/remote-deploy.sh` 로 같은 순서를 쓴다.
# 순서: 백업 → 이전 이미지 보관 → 빌드 → DB 변경 SQL → 재시작 → 확인. 확인이 실패하면 이전 이미지로 되돌린다.
set -euo pipefail
cd "$(dirname "$0")/.."

APP_URL="${APP_URL:-http://localhost/v1/posts}"
APPLIED="$HOME/.own-applied-migrations"
IMAGE="own-server-app"

echo "== $(date -Is) 배포 시작"

echo "== 백업"
bash deploy/backup.sh

echo "== 이전 이미지 보관"
if docker image inspect "$IMAGE:latest" >/dev/null 2>&1; then
  docker tag "$IMAGE:latest" "$IMAGE:prev"
fi

echo "== 이미지 빌드"
docker compose build app

# 이미 실행한 DB 변경 SQL은 ~/.own-applied-migrations 에 이름이 적혀 있다. 새 파일만 날짜 순으로 실행한다.
# 파일이 없으면 처음이라 어디까지 했는지 알 수 없으니 멈춘다 (손으로 한 번 만들어 둔다: ls db/changes | sort > ~/.own-applied-migrations).
if [ ! -f "$APPLIED" ]; then
  echo "!! $APPLIED 가 없다. 지금까지 실행한 변경 SQL 목록을 먼저 만들어 둔다." >&2
  exit 2
fi
echo "== DB 변경 SQL"
for f in $(ls db/changes/*.sql 2>/dev/null | sort); do
  name=$(basename "$f")
  if grep -qxF "$name" "$APPLIED"; then continue; fi
  echo "적용: $name"
  docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" own' < "$f"
  echo "$name" >> "$APPLIED"
done

echo "== 재시작"
docker compose up -d app

echo "== 확인 ($APP_URL)"
for i in $(seq 1 40); do
  if curl -fsS -o /dev/null --max-time 5 "$APP_URL"; then
    echo "== $(date -Is) 배포 성공"
    docker image prune -f >/dev/null 2>&1 || true
    exit 0
  fi
  sleep 3
done

echo "!! 서버가 응답하지 않는다. 이전 이미지로 되돌린다." >&2
docker compose logs app --tail 30 || true
if docker image inspect "$IMAGE:prev" >/dev/null 2>&1; then
  docker tag "$IMAGE:prev" "$IMAGE:latest"
  docker compose up -d --no-build app
fi
exit 1
