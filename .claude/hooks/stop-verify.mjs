// 응답을 끝내려 할 때: 컴파일 + 단위 테스트(./gradlew test, 동시성 테스트 제외).
// 실패하면 exit 2로 Claude가 끝내지 못하고 계속 고치게 한다 (CLAUDE.md 완료 기준).
// 마지막 성공 뒤 소스가 바뀌지 않았으면 다시 돌리지 않는다.
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import path from 'node:path';

try { readFileSync(0, 'utf8'); } catch { /* 입력은 쓰지 않는다 */ }

const projectDir = path.resolve(process.env.CLAUDE_PROJECT_DIR || process.cwd());
const stampFile = path.join(projectDir, 'build', '.claude-stop-verify-ok');

function walk(dir, out) {
  if (!existsSync(dir)) return;
  for (const name of readdirSync(dir)) {
    const p = path.join(dir, name);
    const st = statSync(p);
    if (st.isDirectory()) walk(p, out);
    else out.push(`${path.relative(projectDir, p)}|${st.size}|${st.mtimeMs}`);
  }
}

const entries = [];
walk(path.join(projectDir, 'src'), entries);
for (const f of ['build.gradle', 'settings.gradle', 'gradle/wrapper/gradle-wrapper.properties']) {
  const p = path.join(projectDir, f);
  if (existsSync(p)) {
    const st = statSync(p);
    entries.push(`${f}|${st.size}|${st.mtimeMs}`);
  }
}
const fingerprint = createHash('sha1').update(entries.sort().join('\n')).digest('hex');

if (existsSync(stampFile) && readFileSync(stampFile, 'utf8').trim() === fingerprint) {
  process.exit(0);
}

const isWin = process.platform === 'win32';
const gradlew = path.join(projectDir, isWin ? 'gradlew.bat' : 'gradlew');
// Windows는 .bat을 cmd로 실행해야 한다. 경로에 공백·한글이 있어도 되도록 따옴표로 감싼다.
const result = isWin
  ? spawnSync(`"${gradlew}" test --console=plain -q`, {
      cwd: projectDir, shell: true, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 })
  : spawnSync(gradlew, ['test', '--console=plain', '-q'], {
      cwd: projectDir, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });

if (result.status === 0) {
  mkdirSync(path.dirname(stampFile), { recursive: true });
  writeFileSync(stampFile, fingerprint);
  process.exit(0);
}

const output = `${result.stdout || ''}\n${result.stderr || ''}`.trim().split(/\r?\n/);
const tail = output.slice(-80).join('\n');
process.stderr.write(
  `컴파일 또는 단위 테스트가 실패해서 끝낼 수 없다. 원인을 고친 뒤 다시 끝낸다.\n` +
  `(실행: ${gradlew} test, 종료 코드 ${result.status ?? result.error?.message})\n\n${tail}\n`);
process.exit(2);
