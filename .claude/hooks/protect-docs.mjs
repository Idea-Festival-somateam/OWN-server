// 파일 수정 직전: docs/(own-docs submodule) 안을 고치지 못하게 막는다.
// PRD와 계약은 own-docs 레포에서 사람이 고친다 (docs/HARNESS.md 2장 훅).
import { readFileSync } from 'node:fs';
import path from 'node:path';

const isWin = process.platform === 'win32';

// Windows에서 Git Bash 형식(/c/Users/...)도 C:/Users/...로 바꿔서 비교한다.
function norm(p) {
  if (!p) return p;
  let s = String(p);
  if (isWin) {
    const m = s.match(/^\/([a-zA-Z])\/(.*)$/);
    if (m) s = `${m[1]}:/${m[2]}`;
  }
  return s;
}

const input = JSON.parse(readFileSync(0, 'utf8') || '{}');
const baseCwd = norm(input.cwd) || process.cwd();
const projectDir = path.resolve(norm(process.env.CLAUDE_PROJECT_DIR) || baseCwd);
const docsDir = path.join(projectDir, 'docs');
const tool = input.tool_name;
const ti = input.tool_input || {};

function block(reason) {
  process.stderr.write(
    `${reason}\n docs/는 own-docs 레포(submodule)다. 고칠 내용이 있으면 사용자에게 own-docs에서 고치자고 말한다.\n`);
  process.exit(2);
}

function insideDocs(p) {
  if (!p) return false;
  const abs = path.resolve(baseCwd, norm(p));
  const a = isWin ? abs.toLowerCase() : abs;
  const d = isWin ? docsDir.toLowerCase() : docsDir;
  const rel = path.relative(d, a);
  return rel === '' || (!rel.startsWith('..') && !path.isAbsolute(rel));
}

if (tool === 'Bash') {
  const cmd = String(ti.command || '');
  // docs를 가리키면서 쓰기·삭제·이동·커밋을 하는 명령만 막는다. 읽기(cat, grep, git diff 등)는 둔다.
  const mentionsDocs = /(^|[\s"'=/])docs(\/|\s|"|'|$)/.test(cmd);
  const writes = /(>{1,2}|\bsed\s+-i|\brm\s|\bmv\s|\bcp\s|\btee\s|\btouch\s|\bmkdir\s|git\s+(-C\s+\S*docs\S*\s+)?(commit|push|add|checkout|reset|restore|stash|apply|am|rebase|merge|pull))/.test(cmd);
  const submoduleUpdate = /git\s+submodule\s+update\s+--remote/.test(cmd);
  if (mentionsDocs && writes && !submoduleUpdate) {
    block(`docs/를 바꾸는 명령으로 보여서 막았다: ${cmd}`);
  }
  process.exit(0);
}

const target = ti.file_path || ti.notebook_path;
if (insideDocs(target)) {
  block(`docs/ 안의 파일은 고치지 않는다: ${target}`);
}
process.exit(0);
