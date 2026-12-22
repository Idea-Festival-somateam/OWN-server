#!/bin/bash
# MySQL 백업: 압축해서 ~/backups에 날짜 이름으로 저장하고, 오래된 것은 지운다 (기본 14개만 남김).
# 사용: deploy/backup.sh            (docker-compose.yml이 있는 폴더에서, 또는 아래 APP_DIR로 지정)
# 매일 자동 실행: crontab -e 에 아래 줄을 넣는다. GSM SV VM의 서버 시간은 UTC라서 18:00 UTC가 한국 새벽 3시다.
#   0 18 * * * /home/ubuntu/OWN-server/deploy/backup.sh >> /home/ubuntu/backups/backup.log 2>&1
# 복원: gunzip -c ~/backups/own-날짜.sql.gz | docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" own'
# Redis는 인증코드·속도 제한 같은 잠깐 쓰는 값만 있어서 백업하지 않는다.
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/OWN-server}"
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups}"
KEEP="${KEEP:-14}"

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"
cd "$APP_DIR"

file="$BACKUP_DIR/own-$(date +%Y%m%d-%H%M%S).sql.gz"
tmp="$file.partial"
# 비밀번호는 컨테이너 안의 환경 변수에서 읽는다 (명령줄에 적지 않는다)
docker compose exec -T mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines --no-tablespaces own' 2>/dev/null | gzip > "$tmp"

# 비었거나 너무 작으면 실패로 본다 (덤프 머리말만 있어도 수백 바이트다)
if [ "$(stat -c %s "$tmp")" -lt 500 ]; then
  rm -f "$tmp"
  echo "$(date -Is) 백업 실패: 결과가 비어 있다" >&2
  exit 1
fi
mv "$tmp" "$file"
chmod 600 "$file"

# 오래된 백업 지우기
ls -1t "$BACKUP_DIR"/own-*.sql.gz | tail -n +"$((KEEP + 1))" | xargs -r rm -f
echo "$(date -Is) 백업 완료: $file ($(du -h "$file" | cut -f1)), 남은 백업 $(ls -1 "$BACKUP_DIR"/own-*.sql.gz | wc -l)개"
